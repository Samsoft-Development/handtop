package org.handtop.desktop.music

/** The sections of the Music window, the same in the sidebar and in a narrow window's menu. */
object MusicSections {

    sealed class Item {
        data class Page(val page: MusicPage) : Item()
        data class PlaylistRow(val playlist: Playlist) : Item()
        data object NewPlaylist : Item()
        data class FolderRow(val node: FolderNode) : Item()
    }

    /** The library's pages, the playlists by name and "New playlist…", then the folders with music. */
    fun of(playlists: List<Playlist>, folders: List<FolderNode>): List<Item> =
        listOf(Item.Page(MusicPage.Albums), Item.Page(MusicPage.Artists), Item.Page(MusicPage.Tracks)) +
            playlists.sortedWith(compareBy(NaturalOrder) { it.name }).map { Item.PlaylistRow(it) } +
            Item.NewPlaylist +
            folders.map { Item.FolderRow(it) }
}
