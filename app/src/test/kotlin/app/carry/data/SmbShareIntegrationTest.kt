package app.carry.data

import java.security.Security
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.bouncycastle.jce.provider.BouncyCastleProvider

/**
 * Hits a real Samba when [host] is set via CARRY_SMB_HOST (optional :port).
 *
 * Example:
 *   CARRY_SMB_HOST=127.0.0.1:1445 CARRY_SMB_USER=carry CARRY_SMB_PASS=carrypass ./gradlew :app:testDebugUnitTest --tests SmbShareIntegrationTest
 */
class SmbShareIntegrationTest {
    private val host = System.getenv("CARRY_SMB_HOST")?.trim().orEmpty()

    @Test
    fun listSharesWhenSambaIsAvailable() {
        if (host.isEmpty()) return
        Security.insertProviderAt(BouncyCastleProvider(), 1)
        val smb = SmbDestination()
        val user = System.getenv("CARRY_SMB_USER")?.ifBlank { null }
        val pass = System.getenv("CARRY_SMB_PASS")
        val listing = smb.shareListing(host, user, pass, "")
        assertFalse(
            listing.shares.isEmpty(),
            "Expected disk shares on $host; detail=${listing.detail}",
        )
        val first = listing.shares.first()
        val folders = smb.folders(host, user, pass, "", first, "")
        assertTrue(
            folders.isNotEmpty() || listing.detail == null,
            "Share $first should list folders or report detail",
        )
    }
}