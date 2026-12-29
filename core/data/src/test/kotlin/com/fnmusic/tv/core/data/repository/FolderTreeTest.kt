package com.fnmusic.tv.core.data.repository

import com.fnmusic.tv.core.model.Track
import com.fnmusic.tv.core.model.TrackGuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTreeTest {
    @Test
    fun `builds nested folders with recursive counts and sorted files`() {
        val tree = buildFolderTree(
            listOf(
                track("1", "/vol4/1000/Music/流行/周杰伦/晴天.flac"),
                track("2", "/vol4/1000/Music/流行/周杰伦/夜曲.flac"),
                track("3", "/vol4/1000/Music/流行/梁静茹/勇气.mp3"),
                track("4", "/vol4/1000/Music/根目录.flac"),
                track("5", null),
            ),
        )

        val root = requireNotNull(tree.listing(tree.rootPath))
        assertEquals("/vol4/1000/Music", root.path)
        assertEquals("Music", root.name)
        assertNull(root.parentPath)
        assertEquals(listOf("流行"), root.subfolders.map { it.name })
        assertEquals(4, root.totalTrackCount)
        assertEquals(listOf("根目录.flac"), root.files.map { it.fileName })

        val pop = requireNotNull(tree.listing("/vol4/1000/Music/流行"))
        assertEquals("/vol4/1000/Music", pop.parentPath)
        assertEquals(3, pop.totalTrackCount)
        assertEquals(listOf("周杰伦", "梁静茹"), pop.subfolders.map { it.name })
        assertEquals(2, pop.subfolders.first().trackCount)

        val jay = requireNotNull(tree.listing("/vol4/1000/Music/流行/周杰伦"))
        assertEquals(listOf("夜曲.flac", "晴天.flac"), jay.files.map { it.fileName })
        assertEquals(2, jay.totalTrackCount)
        assertEquals(listOf("2", "1"), tree.tracks(jay.path).map { it.guid.value })
        assertEquals(listOf("2", "1", "3"), tree.tracks(pop.path).map { it.guid.value })
    }

    @Test
    fun `empty tree handles missing paths`() {
        val tree = buildFolderTree(listOf(track("1", null), track("2", "no-directory.flac")))
        assertTrue(tree.isEmpty)
        val root = tree.listing("/")
        assertEquals(0, root?.totalTrackCount)
        assertTrue(root?.files.isNullOrEmpty())
        assertTrue(tree.tracks("/").isEmpty())
    }

    private fun track(guid: String, path: String?): Track = Track(
        guid = TrackGuid(guid),
        title = "Title $guid",
        artistName = null,
        albumName = null,
        coverId = null,
        durationMs = null,
        isCue = false,
        filePath = path,
    )
}
