package com.mediaflow.app.data

import com.mediaflow.app.data.files.FileInfoReader
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.files.RenameError
import com.mediaflow.app.data.files.RenameValidation
import com.mediaflow.app.data.library.FolderEntry
import com.mediaflow.app.data.library.FolderRepository
import com.mediaflow.app.data.library.ImageGrouping
import com.mediaflow.app.data.library.ImageLibraryItem
import com.mediaflow.app.data.library.ImageRepository
import com.mediaflow.app.data.library.ImageSortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileOperationsValidationTest {

    @Test
    fun splitNameAndExtension_preservesExtensionSeparately() {
        assertEquals("Coastal_Drone_4K" to ".mkv", FileOperations.splitNameAndExtension("Coastal_Drone_4K.mkv"))
        assertEquals("archive.tar" to ".gz", FileOperations.splitNameAndExtension("archive.tar.gz"))
        assertEquals("README" to "", FileOperations.splitNameAndExtension("README"))
    }

    @Test
    fun validateRename_rejectsEmptySlashBackslashTooLongAndDuplicate() {
        val siblings = listOf("Alpha.mkv", "Beta.mkv")

        assertEquals(
            RenameValidation.Invalid(RenameError.EMPTY),
            FileOperations.validateRename("   ", ".mkv", siblings, "Alpha.mkv"),
        )
        assertEquals(
            RenameValidation.Invalid(RenameError.INVALID_CHARACTER),
            FileOperations.validateRename("bad/name", ".mkv", siblings, "Alpha.mkv"),
        )
        assertEquals(
            RenameValidation.Invalid(RenameError.INVALID_CHARACTER),
            FileOperations.validateRename("bad\\name", ".mkv", siblings, "Alpha.mkv"),
        )
        assertEquals(
            RenameValidation.Invalid(RenameError.TOO_LONG),
            FileOperations.validateRename("a".repeat(197), ".mkv", siblings, "Alpha.mkv"),
        )
        assertEquals(
            RenameValidation.Invalid(RenameError.DUPLICATE),
            FileOperations.validateRename("beta", ".mkv", siblings, "Alpha.mkv"),
        )
        assertEquals(
            RenameValidation.Valid,
            FileOperations.validateRename("Gamma", ".mkv", siblings, "Alpha.mkv"),
        )
    }

    @Test
    fun sanitizeUrlForDisplayOrShare_stripsUserInfoCredentials() {
        assertEquals(
            "https://nas.local/videos/clip.mp4",
            FileOperations.sanitizeUrlForDisplayOrShare("https://alice:secret@nas.local/videos/clip.mp4"),
        )
    }

    @Test
    fun fileInfoHelpers_computeAspectAndInferMatrixFromHeight() {
        assertEquals("16:9", FileInfoReader.computeDisplayAspectRatio(3840, 2160))
        assertEquals("4:3", FileInfoReader.computeDisplayAspectRatio(640, 480))
        assertEquals("BT.709", FileInfoReader.inferMatrixAssumption(1080))
        assertEquals("BT.709", FileInfoReader.inferMatrixAssumption(720))
        assertEquals("BT.601", FileInfoReader.inferMatrixAssumption(480))
    }

    @Test
    fun folderSortFilterAndPaging_placesDirsFirstAndPagesAbove500() {
        val raw = listOf(
            FolderEntry("1", "u1", "notes.txt", false, "text/plain", 10L, 0L, true, true),
            FolderEntry("2", "u2", "Episode 10.mkv", false, "video/x-matroska", 100L, 0L, true, true),
            FolderEntry("3", "u3", "Episode 2.mkv", false, "video/x-matroska", 100L, 0L, true, true),
            FolderEntry("4", "u4", "Trips", true, "", 0L, 0L, false, false),
        )

        val mediaOnly = FolderRepository.sortAndFilterEntries(raw, showAllFiles = false)
        assertEquals(listOf("Trips", "Episode 2.mkv", "Episode 10.mkv"), mediaOnly.map { it.name })

        val showAll = FolderRepository.sortAndFilterEntries(raw, showAllFiles = true)
        assertEquals(4, showAll.size)

        val bigList = (1..550).map { i ->
            FolderEntry("id_$i", "u_$i", "Video_$i.mp4", false, "video/mp4", 10L, 0L, true, true)
        }
        val page0 = FolderRepository.paginateEntries(bigList, pageIndex = 0)
        assertEquals(200, page0.entries.size)
        assertTrue(page0.hasMore)

        val page2 = FolderRepository.paginateEntries(bigList, pageIndex = 2)
        assertEquals(550, page2.entries.size)
        assertFalse(page2.hasMore)
    }

    @Test
    fun imageRepositoryHelpers_validateRotationFormatAndGrouping() {
        assertTrue(ImageRepository.canSaveRotation("image/jpeg"))
        assertTrue(ImageRepository.canSaveRotation("image/png"))
        assertFalse(ImageRepository.canSaveRotation("image/gif"))
        assertFalse(ImageRepository.canSaveRotation("image/webp"))
        assertFalse(ImageRepository.canSaveRotation("image/heic"))

        val now = 1_700_000_000_000L
        val items = listOf(
            ImageLibraryItem("1", "u1", "IMG_10.jpg", "Camera", 500L, "image/jpeg", 100, 100, now, now),
            ImageLibraryItem("2", "u2", "IMG_2.jpg", "Camera", 900L, "image/jpeg", 100, 100, now - 86_400_000L, now),
            ImageLibraryItem("3", "u3", "Map.png", "Downloads", 200L, "image/png", 100, 100, now - 40L * 86_400_000L, now),
        )

        val byFolder = ImageRepository.groupAndSort(items, "", ImageSortOption.NAME, ImageGrouping.FOLDER, nowMs = now)
        assertEquals(listOf("Camera", "Downloads"), byFolder.map { it.title })
        assertEquals(listOf("IMG_2.jpg", "IMG_10.jpg"), byFolder.first().items.map { it.displayName })

        val byMonth = ImageRepository.groupAndSort(items, "", ImageSortOption.DATE_ADDED, ImageGrouping.MONTH, nowMs = now)
        assertEquals("Today", byMonth.first().title)
        assertEquals("Yesterday", byMonth[1].title)
    }
}
