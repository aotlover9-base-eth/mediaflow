package com.mediaflow.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateVerifierAndManifestTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val verifier = ChecksumVerifier()

    @Test
    fun manifestClient_parsesValidManifestAndChecksCompatibility() {
        val validDigest = "a".repeat(64)
        val json = """
            {
              "versionCode": 2,
              "versionName": "0.1.1",
              "publishedAt": "2026-12-20T10:00:00Z",
              "minSdk": 31,
              "abi": "arm64-v8a",
              "releaseNotes": "Bug fixes and faster seeking.",
              "githubApkUrl": "https://github.com/OWNER/mediaflow/releases/download/v0.1.1/mediaflow-0.1.1-arm64-v8a.apk",
              "driveApkUrl": "https://drive.google.com/uc?export=download&id=FILE_ID",
              "sha256": "$validDigest"
            }
        """.trimIndent()

        val outcome = UpdateManifestClient.parseManifest(json)
        assertTrue(outcome is UpdateOutcome.Success)
        val manifest = (outcome as UpdateOutcome.Success).data
        assertEquals(2, manifest.versionCode)
        assertEquals("0.1.1", manifest.versionName)
        assertTrue(manifest.hasDriveOption)
        assertTrue(UpdateManifestClient.isNewer(manifest, currentVersionCode = 1))
        assertFalse(UpdateManifestClient.isNewer(manifest, currentVersionCode = 2))
        assertTrue(UpdateManifestClient.isCompatible(manifest, deviceSdk = 34, deviceAbis = listOf("arm64-v8a")))
        assertFalse(UpdateManifestClient.isCompatible(manifest, deviceSdk = 30, deviceAbis = listOf("arm64-v8a")))
        assertFalse(UpdateManifestClient.isCompatible(manifest, deviceSdk = 34, deviceAbis = listOf("armeabi-v7a")))
    }

    @Test
    fun manifestClient_rejectsDamagedOrInvalidShaManifest() {
        val badShaJson = """
            {
              "versionCode": 2,
              "versionName": "0.1.1",
              "publishedAt": "2026-12-20T10:00:00Z",
              "minSdk": 31,
              "abi": "arm64-v8a",
              "releaseNotes": "Notes",
              "githubApkUrl": "https://github.com/OWNER/mediaflow/releases/download/v0.1.1/app.apk",
              "driveApkUrl": "",
              "sha256": "NOT_A_VALID_SHA"
            }
        """.trimIndent()

        val res = UpdateManifestClient.parseManifest(badShaJson)
        assertTrue(res is UpdateOutcome.Failure)
        assertEquals(UpdateError.InvalidManifest, (res as UpdateOutcome.Failure).error)

        val brokenJson = UpdateManifestClient.parseManifest("{not json")
        assertTrue(brokenJson is UpdateOutcome.Failure)
        assertEquals(UpdateError.InvalidManifest, (brokenJson as UpdateOutcome.Failure).error)
    }

    @Test
    fun checksumVerifier_verifiesMatchMismatchAndEmptyFile() {
        val sampleFile = tempFolder.newFile("sample.apk")
        sampleFile.writeText("mediaflow-apk-payload")
        val expected = verifier.sha256Hex("mediaflow-apk-payload".toByteArray())

        assertTrue(verifier.verify(sampleFile, expected))
        assertFalse(verifier.verify(sampleFile, "0".repeat(64)))
        assertFalse(verifier.verify(sampleFile, "short"))

        val emptyFile = tempFolder.newFile("empty.apk")
        val emptySha = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        assertEquals(emptySha, verifier.sha256Hex(emptyFile))
        assertTrue(verifier.verify(emptyFile, emptySha))
        assertFalse(verifier.verify(emptyFile, expected))
    }
}
