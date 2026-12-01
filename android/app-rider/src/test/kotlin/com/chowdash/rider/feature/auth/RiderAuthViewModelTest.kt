package com.chowdash.rider.feature.auth

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.rider.fakes.FakeAuthRepository
import com.chowdash.rider.fakes.MainDispatcherRule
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
class RiderAuthViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `signIn validates email and password before calling repository`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = RiderAuthViewModel(authRepository = authRepo)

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
        val viewModel = RiderAuthViewModel(authRepository = authRepo)

        var emittedEvent: RiderAuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onEmailChange("  kwesi.rider@acity.edu.gh ")
        viewModel.onPasswordChange("secret123")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signInCalls.size)
        assertEquals("kwesi.rider@acity.edu.gh", authRepo.signInCalls.first().email)
        assertEquals("secret123", authRepo.signInCalls.first().password)
        assertEquals(RiderAuthEvent.NavigateToGate, emittedEvent)
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }

    @Test
    fun `signUp validates blank fullName and blank phone before calling repository`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = RiderAuthViewModel(authRepository = authRepo)

        viewModel.setMode(RiderAuthMode.SIGN_UP)
        viewModel.onEmailChange("kwesi.rider@acity.edu.gh")
        viewModel.onPasswordChange("pass1234")
        viewModel.onFullNameChange("   ")
        viewModel.onPhoneChange("0244556677")
        viewModel.submit()

        assertTrue(authRepo.signUpCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.errorMessage)

        viewModel.onFullNameChange("Kwesi Boateng")
        viewModel.onPhoneChange("   ")
        viewModel.submit()

        assertTrue(authRepo.signUpCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun `signUp with immediate session emits NavigateToGate`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signUpCreatesImmediateSession = true
        }
        val viewModel = RiderAuthViewModel(authRepository = authRepo)

        var emittedEvent: RiderAuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.setMode(RiderAuthMode.SIGN_UP)
        viewModel.onFullNameChange("  Kwesi Boateng  ")
        viewModel.onPhoneChange(" 0244556677 ")
        viewModel.onEmailChange("  kwesi.rider@acity.edu.gh ")
        viewModel.onPasswordChange("pass1234")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signUpCalls.size)
        val call = authRepo.signUpCalls.first()
        assertEquals("kwesi.rider@acity.edu.gh", call.email)
        assertEquals("pass1234", call.password)
        assertEquals("Kwesi Boateng", call.fullName)
        assertEquals("0244556677", call.phone)
        assertEquals(RiderAuthEvent.NavigateToGate, emittedEvent)
        assertNull(viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }

    @Test
    fun `signUp without immediate session shows email confirmation notice and does not navigate`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signUpCreatesImmediateSession = false
        }
        val viewModel = RiderAuthViewModel(authRepository = authRepo)

        var emittedEvent: RiderAuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.setMode(RiderAuthMode.SIGN_UP)
        viewModel.onFullNameChange("Kwesi Boateng")
        viewModel.onPhoneChange("0244556677")
        viewModel.onEmailChange("kwesi.rider@acity.edu.gh")
        viewModel.onPasswordChange("pass1234")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signUpCalls.size)
        assertNull(emittedEvent)
        assertEquals(RiderAuthViewModel.EMAIL_CONFIRMATION_NOTICE, viewModel.uiState.value.infoMessage)
        assertEquals(RiderAuthMode.SIGN_IN, viewModel.uiState.value.mode)
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }

    @Test
    fun `server error is surfaced cleanly in uiState`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signInError = AppErrorException(AppError.Unauthorized("Invalid login credentials"))
        }
        val viewModel = RiderAuthViewModel(authRepository = authRepo)

        viewModel.onEmailChange("kwesi.rider@acity.edu.gh")
        viewModel.onPasswordChange("wrongpass")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("Invalid login credentials", viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }
}
