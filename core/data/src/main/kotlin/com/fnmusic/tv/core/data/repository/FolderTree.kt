package com.fnmusic.tv.core.data.repository

import com.fnmusic.tv.core.model.Track

/** 文件夹内的一首歌曲，[fileName] 为磁盘上的真实文件名。 */
data class FolderFile(
    val track: Track,
    val fileName: String,
)

/** 文件夹树中的一个子目录；[trackCount] 含所有子目录的歌曲总数。 */
data class FolderEntry(
    val path: String,
    val name: String,
    val trackCount: Int,
    val fileCount: Int,
)

/** 某一层文件夹的展示数据。 */
data class FolderListing(
    val path: String,
    val name: String,
    val parentPath: String?,
    val subfolders: List<FolderEntry>,
    val files: List<FolderFile>,
    val totalTrackCount: Int,
)

internal class FolderNode(val path: String, val name: String) {
    val children = LinkedHashMap<String, FolderNode>()
    val files = mutableListOf<FolderFile>()
    var totalTrackCount: Int = 0
        private set

    fun finalize() {
        children.values.forEach(FolderNode::finalize)
        totalTrackCount = files.size + children.values.sumOf { it.totalTrackCount }
    }
}

/** 由曲库曲目的文件路径构建的目录树，供「按文件夹浏览」与目录队列使用。 */
class FolderTree internal constructor(private val root: FolderNode) {
    val rootPath: String get() = root.path
    val isEmpty: Boolean get() = root.totalTrackCount == 0

    fun listing(path: String): FolderListing? {
        val node = find(path) ?: return null
        return FolderListing(
            path = node.path,
            name = node.name,
            parentPath = node.path.takeIf { it != root.path }?.let(::parentPathOf),
            subfolders = node.sortedChildren().map {
                FolderEntry(it.path, it.name, it.totalTrackCount, it.files.size)
            },
            files = node.sortedFiles(),
            totalTrackCount = node.totalTrackCount,
        )
    }

    /** 返回该目录及所有子目录中的歌曲，顺序与界面浏览顺序一致。 */
    fun tracks(path: String): List<Track> {
        val node = find(path) ?: return emptyList()
        val result = mutableListOf<Track>()
        fun collect(current: FolderNode) {
            current.sortedChildren().forEach(::collect)
            current.sortedFiles().forEach { result += it.track }
        }
        collect(node)
        return result
    }

    private fun find(path: String): FolderNode? {
        val normalized = normalizePath(path)
        if (normalized == root.path) return root
        val relative = normalized.removePrefix(root.path).trim('/')
        var node = root
        for (segment in relative.split('/').filter(String::isNotBlank)) {
            node = node.children[segment] ?: return null
        }
        return node
    }
}

private fun FolderNode.sortedChildren(): List<FolderNode> =
    children.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

private fun FolderNode.sortedFiles(): List<FolderFile> =
    files.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.fileName })

/** 根据曲目路径构建目录树；缺少路径信息的曲目会被忽略。 */
fun buildFolderTree(tracks: List<Track>): FolderTree {
    val located = tracks.mapNotNull { track ->
        val path = track.filePath?.trim()?.replace('\\', '/')
            ?.takeIf { it.isNotBlank() && it.contains('/') }
            ?: return@mapNotNull null
        track to normalizePath(path)
    }
    val rootPath = commonDirectoryPrefix(located.map { it.second })
    val root = FolderNode(rootPath, displayName(rootPath))
    located.forEach { (track, path) ->
        val directory = parentPathOf(path)
        val fileName = path.substringAfterLast('/')
        val relative = directory.removePrefix(rootPath).trim('/')
        var node = root
        var currentPath = rootPath
        for (segment in relative.split('/').filter(String::isNotBlank)) {
            currentPath = joinPath(currentPath, segment)
            node = node.children.getOrPut(segment) { FolderNode(currentPath, segment) }
        }
        node.files += FolderFile(track, fileName)
    }
    root.finalize()
    return FolderTree(root)
}

private fun commonDirectoryPrefix(paths: List<String>): String {
    if (paths.isEmpty()) return "/"
    var prefix = directorySegments(parentPathOf(paths.first()))
    for (path in paths.drop(1)) {
        val segments = directorySegments(parentPathOf(path))
        prefix = prefix.zip(segments).takeWhile { (left, right) -> left == right }.map { it.first }
        if (prefix.isEmpty()) break
    }
    return if (prefix.isEmpty()) "/" else "/" + prefix.joinToString("/")
}

private fun directorySegments(path: String): List<String> =
    path.split('/').filter(String::isNotBlank)

private fun displayName(path: String): String =
    normalizePath(path).substringAfterLast('/').ifBlank { normalizePath(path) }

private fun parentPathOf(path: String): String {
    val normalized = normalizePath(path)
    val index = normalized.lastIndexOf('/')
    return if (index <= 0) "/" else normalized.substring(0, index)
}

private fun joinPath(directory: String, segment: String): String =
    if (directory == "/") "/$segment" else "$directory/$segment"

internal fun normalizePath(path: String): String {
    val collapsed = path.trim().replace('\\', '/').replace(Regex("/+"), "/")
    return if (collapsed.length > 1) collapsed.trimEnd('/') else collapsed
}
