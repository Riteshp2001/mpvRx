// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.presentation.crash

import org.junit.Assert.assertEquals
import org.junit.Test

class DebugLogRedactionTest {
  @Test
  fun diagnosticLinesKeepRequestContextButNotAuthenticatedUrls() {
    assertEquals(
      """HTTP 401 for "https://[redacted]" after redirect from http://[redacted]""",
      redactDiagnosticHttpUrls(
        """HTTP 401 for "https://music.example.test/rest/stream?t=test-token&s=test-salt" """ +
          "after redirect from http://test-user:test-password@media.example.test/path",
      ),
    )
  }
}
