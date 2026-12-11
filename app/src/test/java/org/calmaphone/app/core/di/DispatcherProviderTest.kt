package org.calmaphone.app.core.di

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Test

class DispatcherProviderTest {

    @Test
    fun defaultDispatcherProvider_returnsStandardDispatchers() {
        val provider = DefaultDispatcherProvider()
        assertThat(provider.main).isEqualTo(Dispatchers.Main)
        assertThat(provider.io).isEqualTo(Dispatchers.IO)
        assertThat(provider.default).isEqualTo(Dispatchers.Default)
        assertThat(provider.unconfined).isEqualTo(Dispatchers.Unconfined)
    }

    @Test
    fun testDispatcherProvider_returnsTestDispatcherForAll() {
        val testDispatcher = StandardTestDispatcher()
        val provider = TestDispatcherProvider(testDispatcher)
        assertThat(provider.main).isEqualTo(testDispatcher)
        assertThat(provider.io).isEqualTo(testDispatcher)
        assertThat(provider.default).isEqualTo(testDispatcher)
        assertThat(provider.unconfined).isEqualTo(testDispatcher)
    }
}
