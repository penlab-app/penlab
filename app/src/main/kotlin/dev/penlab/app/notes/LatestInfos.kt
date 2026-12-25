package dev.penlab.app.notes

/**
 * The newest details (page count, layers, title, ...) of notebooks whose details changed since the library was last read.
 *
 * Details are changed on the main thread, written on the file thread and read back with the whole library. A list that was read
 * before a write, or not read again yet, still holds the old ones: opening a notebook from it laid out too few pages, and the
 * next save made that permanent. So whoever needs a notebook's details asks here first.
 */
class LatestInfos {
  private class Entry(val info: NotebookInfo, var written: Boolean = false)

  private val entries = HashMap<String, Entry>()

  /** [info] is how its notebook is from now on. */
  @Synchronized fun changed(info: NotebookInfo) {
    entries[info.id] = Entry(info)
  }

  /** [info] is on the disk. */
  @Synchronized fun written(info: NotebookInfo) {
    entries[info.id]?.takeIf { it.info === info }?.written = true
  }

  @Synchronized fun of(id: String): NotebookInfo? = entries[id]?.info

  /** What is on the disk now, for [over]. Ask before reading the library. */
  @Synchronized fun onDisk(): List<NotebookInfo> = entries.values.filter { it.written }.map { it.info }

  /** What could not be written yet. */
  @Synchronized fun waiting(): List<NotebookInfo> = entries.values.filterNot { it.written }.map { it.info }

  /** The library as [read] from the disk, which had [onDisk] before it was read, with everything changed since. */
  @Synchronized fun over(read: List<NotebookInfo>, onDisk: List<NotebookInfo>): List<NotebookInfo> {
    for (info in onDisk) if (entries[info.id]?.info === info) entries.remove(info.id)
    return read.map { entries[it.id]?.info ?: it }
  }
}
