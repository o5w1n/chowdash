package com.chowdash.vendor.feature.auth

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.vendor.fakes.FakeAuthRepository
import com.chowdash.vendor.fakes.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VendorAuthViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `signIn validates email and password before calling repository`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = VendorAuthViewModel(authRepository = authRepo)

        viewModel.onEmailChange("not-an-email")
        viewModel.onPasswordChange("12345")
        viewModel.submit()

        assertTrue(authRepo.signInCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `signIn succeeds and emits NavigateToGate`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = VendorAuthViewModel(authRepository = authRepo)

        var emittedEvent: VendorAuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onEmailChange("  efua@acity.edu.gh ")
        viewModel.onPasswordChange("secret123")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signInCalls.size)
        assertEquals("efua@acity.edu.gh", authRepo.signInCalls.first().email)
        assertEquals("secret123", authRepo.signInCalls.first().password)
        assertEquals(VendorAuthEvent.NavigateToGate, emittedEvent)
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }

    @Test
    fun `signUp validates fullName and phone and emits NavigateToGate when session is created`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signUpCreatesImmediateSession = true
        }
        val viewModel = VendorAuthViewModel(authRepository = authRepo)

        viewModel.setMode(VendorAuthMode.SIGN_UP)
        viewModel.onEmailChange("efua@acity.edu.gh")
        viewModel.onPasswordChange("pass1234")
        viewModel.onFullNameChange("   ")
        viewModel.onPhoneChange("0244112233")
        viewModel.submit()

        assertTrue(authRepo.signUpCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.errorMessage)

        var emittedEvent: VendorAuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onFullNameChange("  Efua Mensah  ")
        viewModel.onPhoneChange(" 0244112233 ")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signUpCalls.size)
        val call = authRepo.signUpCalls.first()
        assertEquals("efua@acity.edu.gh", call.email)
        assertEquals("pass1234", call.password)
        assertEquals("Efua Mensah", call.fullName)
        assertEquals("0244112233", call.phone)
        assertEquals(VendorAuthEvent.NavigateToGate, emittedEvent)
        assertNull(viewModel.uiState.value.infoMessage)
        collectJob.cancel()
    }

    @Test
    fun `signUp without immediate session shows email confirmation notice and does not navigate to Gate`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signUpCreatesImmediateSession = false
        }
        val viewModel = VendorAuthViewModel(authRepository = authRepo)

        var emittedEvent: VendorAuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.setMode(VendorAuthMode.SIGN_UP)
        viewModel.onFullNameChange("Efua Mensah")
        viewModel.onPhoneChange("0244112233")
        viewModel.onEmailChange("efua@acity.edu.gh")
        viewModel.onPasswordChange("pass1234")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signUpCalls.size)
        assertNull(emittedEvent)
        assertEquals(VendorAuthViewModel.EMAIL_CONFIRMATION_NOTICE, viewModel.uiState.value.infoMessage)
        assertEquals(VendorAuthMode.SIGN_IN, viewModel.uiState.value.mode)
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }

    @Test
    fun `server error is surfaced cleanly in uiState`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signInError = AppErrorException(AppError.Unauthorized("Invalid login credentials"))
        }
        val viewModel = VendorAuthViewModel(authRepository = authRepo)

        viewModel.onEmailChange("efua@acity.edu.gh")
        viewModel.onPasswordChange("wrongpass")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("Invalid login credentials", viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }
}
