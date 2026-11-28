package org.handtop.desktop.music

import java.text.Collator

/**
 * One music file from Android's media catalog. [artist], [albumArtist] and [album] are null when
 * unknown. [folder] is like "Music/Artist/Album"; a card's files start with its volume name.
 */
data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val albumId: Long,
    val disc: Int,
    val number: Int,
    val durationMs: Long,
    val dateAdded: Long,
    val fileName: String,
    val folder: String,
    /** The file's type from Android's catalog, e.g. "audio/mpeg" (spares ExoPlayer guessing it from the URI). */
    val mime: String? = null,
)

/**
 * An album. [artist] is the album artist, else the one artist of all its tracks, else null;
 * [various] marks an album of several artists with no album artist.
 */
data class Album(val id: Long, val title: String?, val artist: String?, val various: Boolean, val tracks: List<Track>)

/** An artist (null = unknown): albums where they are the album's artist, and every track of theirs. */
data class Artist(val name: String?, val albums: List<Album>, val tracks: List<Track>)

/** A folder with music somewhere inside: subfolders with music, then its own tracks. */
class FolderNode(val path: String, val name: String, val folders: List<FolderNode>, val tracks: List<Track>) {

    /** All tracks inside, subfolders included. */
    val count: Int = tracks.size + folders.sumOf { it.count }

    /** Everything inside, in the order shown: subfolders first (in order), then own tracks. */
    fun allTracks(): List<Track> = folders.flatMap { it.allTracks() } + tracks
}

data class SearchResult(val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>) {
    companion object {
        val NONE = SearchResult(emptyList(), emptyList(), emptyList())
    }
}

/** The music library built once from a list of tracks. Pure; build it off the main thread. */
class Library(all: List<Track>) {

    private val source = all

    val tracks: List<Track>
    val albums: List<Album>
    val artists: List<Artist>
    val folders: List<FolderNode>

    private val byId: Map<Long, Track>
    private val byPath: Map<String, Track>
    private val albumById: Map<Long, Album>
    private val artistByName: Map<String?, Artist>
    private val folderByPath = HashMap<String, FolderNode>()

    init {
        val names = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val nullsLastNames = nullsLast(Comparator<String> { a, b -> names.compare(a, b) })

        tracks = all.sortedWith(
            compareBy<Track, String>(NaturalOrder) { it.title }
                .thenBy(nullsLastNames) { it.artist }
                .thenBy { it.id },
        )
        byId = all.associateBy { it.id }
        byPath = all.associateBy { key(it.folder, it.fileName) }

        val inAlbum = compareBy<Track>({ it.disc }, { it.number })
            .thenBy(NaturalOrder) { it.title }
            .thenBy { it.id }
        albums = all.groupBy { it.albumId }.map { (id, list) -> album(id, list.sortedWith(inAlbum)) }
            .sortedWith(
                compareBy<Album, String?>(nullsLastNames) { it.title }
                    .thenBy(nullsLastNames) { it.artist }
                    .thenBy { it.id },
            )
        albumById = albums.associateBy { it.id }

        artists = buildArtists().sortedWith(compareBy(nullsLastNames) { it.name })
        artistByName = artists.associateBy { it.name }

        folders = buildFolders()
    }

    private fun album(id: Long, list: List<Track>): Album {
        val title = list.firstNotNullOfOrNull { it.album }
        val albumArtist = list.firstNotNullOfOrNull { it.albumArtist }
        val trackArtists = list.mapNotNull { it.artist }.distinct()
        val artist = albumArtist ?: trackArtists.singleOrNull()
        return Album(id, title, artist, various = artist == null && trackArtists.size >= 2, tracks = list)
    }

    private fun buildArtists(): List<Artist> {
        val albumsOf = LinkedHashMap<String?, MutableList<Album>>()
        val tracksOf = LinkedHashMap<String?, LinkedHashSet<Track>>()
        for (album in albums) {
            if (album.artist != null || !album.various) albumsOf.getOrPut(album.artist) { ArrayList() } += album
        }
        // Tracks in album order, so an artist's page reads like their records.
        for (album in albums) {
            for (track in album.tracks) {
                tracksOf.getOrPut(track.artist) { LinkedHashSet() } += track
                if (album.artist != null && album.artist != track.artist) {
                    tracksOf.getOrPut(album.artist) { LinkedHashSet() } += track
                }
            }
        }
        val all = LinkedHashSet<String?>().apply { addAll(albumsOf.keys); addAll(tracksOf.keys) }
        return all.map { name ->
            Artist(name, albumsOf[name].orEmpty(), tracksOf[name]?.toList().orEmpty())
        }
    }

    private fun buildFolders(): List<FolderNode> {
        val own = HashMap<String, MutableList<Track>>()
        val children = HashMap<String, MutableSet<String>>()
        val roots = HashSet<String>()
        for (track in source) {
            own.getOrPut(track.folder) { ArrayList() } += track
            var path = track.folder
            while (true) {
                val parent = path.substringBeforeLast('/', "")
                if (parent.isEmpty() || parent == path) {
                    roots += path
                    break
                }
                if (!children.getOrPut(parent) { HashSet() }.add(path)) break
                path = parent
            }
        }

        fun node(path: String): FolderNode {
            val subfolders = children[path].orEmpty().map { node(it) }.sortedWith(compareBy(NaturalOrder) { it.name })
            val files = own[path].orEmpty().sortedWith(compareBy<Track, String>(NaturalOrder) { it.fileName }.thenBy { it.id })
            return FolderNode(path, path.substringAfterLast('/'), subfolders, files).also { folderByPath[path] = it }
        }
        return roots.map { node(it) }.sortedWith(compareBy(NaturalOrder) { it.name })
    }

    fun album(id: Long): Album? = albumById[id]

    fun artist(name: String?): Artist? = artistByName[name]

    fun folder(path: String): FolderNode? = folderByPath[path]

    fun track(id: Long): Track? = byId[id]

    fun track(folder: String, fileName: String): Track? = byPath[key(folder, fileName)]

    private val trackKeys: List<Pair<Track, String>> by lazy {
        tracks.map { it to Tags.searchKey(listOfNotNull(it.title, it.artist, it.album, it.albumArtist).joinToString("\n")) }
    }
    private val albumKeys: List<Pair<Album, String>> by lazy {
        albums.map { it to Tags.searchKey(listOfNotNull(it.title, it.artist).joinToString("\n")) }
    }
    private val artistKeys: List<Pair<Artist, String>> by lazy {
        artists.mapNotNull { a -> a.name?.let { a to Tags.searchKey(it) } }
    }

    /** Tracks (by title, artist, album), albums and artists whose text contains [query]. */
    fun search(query: String): SearchResult {
        val key = Tags.searchKey(query.trim())
        if (key.isEmpty()) return SearchResult.NONE
        return SearchResult(
            trackKeys.filter { key in it.second }.map { it.first },
            albumKeys.filter { key in it.second }.map { it.first },
            artistKeys.filter { key in it.second }.map { it.first },
        )
    }

    /** Only the tracks in the [chosen] folders (subfolders included). */
    fun within(chosen: Set<String>): Library = Library(source.filter { inFolders(it.folder, chosen) })

    companion object {
        val EMPTY = Library(emptyList())

        /** True when [folder] is one of [chosen] or inside one of them. */
        fun inFolders(folder: String, chosen: Set<String>): Boolean =
            chosen.any { folder == it || folder.startsWith("$it/") }

        private fun key(folder: String, fileName: String) = "$folder\u0000$fileName"
    }
}
