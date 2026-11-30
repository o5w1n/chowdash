package com.chowdash.customer.feature.auth

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.customer.fakes.FakeAuthRepository
import com.chowdash.customer.fakes.MainDispatcherRule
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
class AuthViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `signIn validates email and password before calling repository`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = AuthViewModel(authRepository = authRepo, returnToCheckout = false)

        viewModel.onEmailChange("invalid-email")
        viewModel.onPasswordChange("12345")
        viewModel.submit()

        assertTrue(authRepo.signInCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `signIn succeeds and emits AuthSuccess preserving returnToCheckout`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = AuthViewModel(authRepository = authRepo, returnToCheckout = true)

        var emittedEvent: AuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onEmailChange("  kwame@acity.edu.gh ")
        viewModel.onPasswordChange("secret123")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signInCalls.size)
        assertEquals("kwame@acity.edu.gh", authRepo.signInCalls.first().email)
        assertEquals("secret123", authRepo.signInCalls.first().password)
        assertEquals(AuthEvent.AuthSuccess(returnToCheckout = true), emittedEvent)
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }

    @Test
    fun `signIn surfaces repository error message`() = runTest {
        val authRepo = FakeAuthRepository().apply {
            signInError = AppErrorException(AppError.Unauthorized("Invalid login credentials"))
        }
        val viewModel = AuthViewModel(authRepository = authRepo, returnToCheckout = false)

        viewModel.onEmailChange("kwame@acity.edu.gh")
        viewModel.onPasswordChange("wrongpass")
        viewModel.submit()

        assertEquals("Invalid login credentials", viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `signUp requires fullName and phone and passes trimmed fields to repository`() = runTest {
        val authRepo = FakeAuthRepository()
        val viewModel = AuthViewModel(authRepository = authRepo, returnToCheckout = false)

        viewModel.setMode(AuthMode.SIGN_UP)
        viewModel.onEmailChange("ama@acity.edu.gh")
        viewModel.onPasswordChange("pass1234")
        viewModel.onFullNameChange("   ")
        viewModel.onPhoneChange("0249998888")
        viewModel.submit()

        assertTrue(authRepo.signUpCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.errorMessage)

        var emittedEvent: AuthEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onFullNameChange("  Ama Boateng  ")
        viewModel.onPhoneChange(" 0249998888 ")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepo.signUpCalls.size)
        val call = authRepo.signUpCalls.first()
        assertEquals("ama@acity.edu.gh", call.email)
        assertEquals("pass1234", call.password)
        assertEquals("Ama Boateng", call.fullName)
        assertEquals("0249998888", call.phone)
        assertEquals(AuthEvent.AuthSuccess(returnToCheckout = false), emittedEvent)
        collectJob.cancel()
    }
}
