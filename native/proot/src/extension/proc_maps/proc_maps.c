/* Added by HandTop: /proc/<PID>/maps with guest paths.
 *
 * The kernel names each mapped file in /proc/<PID>/maps by its host path, which under PRoot is
 * a path inside the host rootfs (".../files/linux/rootfs/usr/lib/libfoo.so") that does not exist
 * in the guest.  Programs that find their own files from it go wrong: VLC computes its plugin
 * directory this way and started without a single plugin.  Like the mountinfo extension does
 * for mountinfo, opening such a file opens a copy instead, written when it is opened, in which
 * every path PRoot can detranslate is the guest one.  */
#include "extension/extension.h"
#include "path/path.h"           /* detranslate_path,  */
#include "path/temp.h"           /* create_temp_file,  */
#include <ctype.h>               /* isdigit,  */
#include <linux/limits.h>        /* PATH_MAX,  */
#include <stdbool.h>             /* bool,  */
#include <stdio.h>               /* FILE, getline, fwrite */
#include <stdlib.h>              /* free,  */
#include <string.h>              /* strncmp, strcmp, memcpy */

/** Whether @path is "/proc/<PID>/maps" or "/proc/<PID>/task/<TID>/maps".  */
static bool is_maps_path(const char *path)
{
	if (strncmp(path, "/proc/", 6) != 0)
		return false;
	const char *p = path + 6;
	if (!isdigit((unsigned char) *p))
		return false;
	while (isdigit((unsigned char) *p))
		p++;
	if (strncmp(p, "/task/", 6) == 0) {
		p += 6;
		if (!isdigit((unsigned char) *p))
			return false;
		while (isdigit((unsigned char) *p))
			p++;
	}
	return strcmp(p, "/maps") == 0;
}

/**
 * Writes @line (@length bytes, a line of a maps file) to @out with its path, if any, in the
 * guest's terms.  The path starts at the line's first '/': the columns before it (addresses,
 * permissions, offset, device, inode) never hold one.  A " (deleted)" mark stays at the end.
 */
static void write_line(Tracee *tracee, FILE *out, const char *line, size_t length)
{
	static const char deleted[] = " (deleted)";
	const size_t deleted_length = sizeof(deleted) - 1;

	const char *name = memchr(line, '/', length);
	if (name == NULL)
		goto verbatim;

	size_t prefix_length = name - line;
	size_t name_length = length - prefix_length;
	if (name_length > 0 && name[name_length - 1] == '\n')
		name_length--;
	bool is_deleted = name_length >= deleted_length
		&& memcmp(name + name_length - deleted_length, deleted, deleted_length) == 0;
	if (is_deleted)
		name_length -= deleted_length;
	if (name_length >= PATH_MAX)
		goto verbatim;

	char path[PATH_MAX];
	memcpy(path, name, name_length);
	path[name_length] = '\0';
	/* 0: nothing to change (a symmetric binding such as /dev); < 0: not a guest path (the
	 * loader, from the app's own directory).  */
	if (detranslate_path(tracee, path, NULL) <= 0)
		goto verbatim;

	fwrite(line, prefix_length, 1, out);
	fputs(path, out);
	if (is_deleted)
		fputs(deleted, out);
	fputc('\n', out);
	return;

verbatim:
	fwrite(line, length, 1, out);
}

/** Points @path, the host path the tracee is opening, to a guest-path copy of a maps file.  */
static void proc_maps_check_open_path(Tracee *tracee, char path[PATH_MAX])
{
	if (!is_maps_path(path))
		return;

	FILE *real = fopen(path, "r");
	if (real == NULL)
		return;

	const char *copy_path = create_temp_file(tracee->ctx, "maps");
	FILE *copy = copy_path != NULL ? fopen(copy_path, "w") : NULL;
	if (copy == NULL) {
		fclose(real);
		return;
	}

	char *line = NULL;
	size_t capacity = 0;
	ssize_t length;
	while ((length = getline(&line, &capacity, real)) > 0)
		write_line(tracee, copy, line, length);

	free(line);
	bool written = fclose(copy) == 0;
	fclose(real);

	if (written)
		strncpy(path, copy_path, PATH_MAX);
}

int proc_maps_callback(Extension *extension, ExtensionEvent event,
		intptr_t data1, intptr_t data2 UNUSED)
{
	switch (event) {
	case TRANSLATED_PATH: {
		Tracee *tracee = TRACEE(extension);
		Sysnum num = get_sysnum(tracee, ORIGINAL);
		if (num == PR_open || num == PR_openat)
			proc_maps_check_open_path(tracee, (char *) data1);
		return 0;
	}

	default:
		return 0;
	}
}
