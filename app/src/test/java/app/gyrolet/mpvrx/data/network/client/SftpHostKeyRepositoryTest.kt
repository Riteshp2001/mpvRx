/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.data.network.client

import com.jcraft.jsch.HostKeyRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class SftpHostKeyRepositoryTest {
  @Test
  fun inspectionReportsFingerprintWithoutTrustingTheKey() {
    val inspector = SftpHostKeyRepository()

    assertNull(inspector.presentedFingerprint)
    repeat(2) {
      assertEquals(HostKeyRepository.NOT_INCLUDED, inspector.check(HOST, hostKeyBlob()))
      assertEquals(FINGERPRINT, inspector.presentedFingerprint)
    }
  }

  @Test
  fun anApprovedFingerprintRejectsAChangedKeyAndDoesNotLearnIt() {
    val verifier = SftpHostKeyRepository(FINGERPRINT)
    val approved = hostKeyBlob()
    val changed = hostKeyBlob().apply { this[lastIndex] = 0 }

    assertEquals(HostKeyRepository.OK, verifier.check(HOST, approved))
    assertEquals(HostKeyRepository.CHANGED, verifier.check(HOST, changed))
    assertEquals(HostKeyRepository.CHANGED, verifier.check(HOST, changed))
    assertEquals(HostKeyRepository.OK, verifier.check(HOST, approved))
  }

  private fun hostKeyBlob(): ByteArray =
    ByteBuffer
      .allocate(51)
      .putInt(11)
      .put("ssh-ed25519".toByteArray())
      .putInt(32)
      .put(ByteArray(32) { it.toByte() })
      .array()

  private companion object {
    const val HOST = "fixture.invalid"
    const val FINGERPRINT = "SHA256:ZkAslGjFiUHdGf/WUL8rQvkib4PTvQatUV0OUQSncCA"
  }
}
