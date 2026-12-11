package org.calmaphone.app.core.util

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class CatchNonCancellationTest {

    @Test
    fun `runCatchingNonCancellation returns success on normal completion`() {
        val result = runCatchingNonCancellation { "ok" }
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isEqualTo("ok")
    }

    @Test
    fun `runCatchingNonCancellation captures general exceptions`() {
        val result = runCatchingNonCancellation {
            throw IOException("network broke")
        }
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
    }

    @Test
    fun `runCatchingNonCancellation rethrows CancellationException`() {
        assertThrows(CancellationException::class.java) {
            runCatchingNonCancellation {
                throw CancellationException("coroutine cancelled")
            }
        }
    }

    @Test
    fun `catchNonCancellation returns value or null on exception`() {
        val value = catchNonCancellation { 42 }
        assertThat(value).isEqualTo(42)

        val failed: Int? = catchNonCancellation {
            throw IllegalStateException("failed")
        }
        assertThat(failed).isNull()
    }

    @Test
    fun `catchNonCancellation rethrows CancellationException`() {
        assertThrows(CancellationException::class.java) {
            catchNonCancellation {
                throw CancellationException("cancelled")
            }
        }
    }

    @Test
    fun `suspend variants capture exceptions and rethrow CancellationException`() = runTest {
        val success = runSuspendCatchingNonCancellation { "suspend ok" }
        assertThat(success.getOrNull()).isEqualTo("suspend ok")

        val failed: String? = catchSuspendNonCancellation {
            throw RuntimeException("boom")
        }
        assertThat(failed).isNull()

        try {
            catchSuspendNonCancellation {
                throw CancellationException("cancelled suspend")
            }
            fail("Expected CancellationException")
        } catch (e: CancellationException) {
            assertThat(e.message).isEqualTo("cancelled suspend")
        }
    }
}
