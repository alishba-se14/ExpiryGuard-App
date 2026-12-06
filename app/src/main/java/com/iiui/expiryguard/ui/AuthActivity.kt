package com.iiui.expiryguard.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityAuthBinding
import com.iiui.expiryguard.logic.PasswordHasher
import com.iiui.expiryguard.logic.Validators

/**
 * Optional local Login / Sign up screen.
 * Accounts are stored locally in ExpiryGuard.db (salted SHA-256) and never block pantry access.
 */
class AuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthBinding
    private var isSignUpMode = false
    private var fromOnboarding = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs(this).applyTheme()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        fromOnboarding = intent.getBooleanExtra(EXTRA_FROM_ONBOARDING, false)

        ViewCompat.setOnApplyWindowInsetsListener(binding.authRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        if (fromOnboarding) {
            binding.btnBack.visibility = View.GONE
            binding.btnSkip.visibility = View.VISIBLE
        } else {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnSkip.visibility = View.GONE
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnSkip.setOnClickListener { continueAsGuest() }
        binding.btnContinueGuest.setOnClickListener { continueAsGuest() }

        binding.tabLogin.setOnClickListener { setMode(signUp = false) }
        binding.tabSignUp.setOnClickListener { setMode(signUp = true) }
        binding.btnSubmit.setOnClickListener { submitForm() }

        binding.etEmail.doAfterTextChanged { binding.tilEmail.error = null }
        binding.etPassword.doAfterTextChanged { binding.tilPassword.error = null }
        binding.etConfirmPassword.doAfterTextChanged { binding.tilConfirmPassword.error = null }

        val initialSignUp = savedInstanceState?.getBoolean(STATE_SIGN_UP_MODE, false) ?: false
        setMode(signUp = initialSignUp)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SIGN_UP_MODE, isSignUpMode)
    }

    private fun setMode(signUp: Boolean) {
        isSignUpMode = signUp
        binding.tilEmail.error = null
        binding.tilPassword.error = null
        binding.tilConfirmPassword.error = null

        val primaryColor = ContextCompat.getColor(this, R.color.eg_primary)
        val onPrimaryColor = ContextCompat.getColor(this, R.color.eg_on_primary)
        val textPrimaryColor = ContextCompat.getColor(this, R.color.eg_text_primary)

        if (signUp) {
            binding.tabSignUp.backgroundTintList = ColorStateList.valueOf(primaryColor)
            binding.tabSignUp.setTextColor(onPrimaryColor)
            binding.tabLogin.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.tabLogin.setTextColor(textPrimaryColor)

            binding.tilConfirmPassword.visibility = View.VISIBLE
            binding.etPassword.imeOptions = EditorInfo.IME_ACTION_NEXT
            binding.btnSubmit.setText(R.string.auth_btn_signup)
        } else {
            binding.tabLogin.backgroundTintList = ColorStateList.valueOf(primaryColor)
            binding.tabLogin.setTextColor(onPrimaryColor)
            binding.tabSignUp.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.tabSignUp.setTextColor(textPrimaryColor)

            binding.tilConfirmPassword.visibility = View.GONE
            binding.etPassword.imeOptions = EditorInfo.IME_ACTION_DONE
            binding.btnSubmit.setText(R.string.auth_btn_login)
        }
    }

    private fun submitForm() {
        val email = binding.etEmail.text?.toString().orEmpty().trim()
        val password = binding.etPassword.text?.toString().orEmpty()
        val confirm = binding.etConfirmPassword.text?.toString().orEmpty()

        var hasError = false

        val emailResult = Validators.validateEmail(email)
        if (!emailResult.isValid) {
            binding.tilEmail.error = when (emailResult.error) {
                Validators.EmailError.BLANK -> getString(R.string.error_email_required)
                Validators.EmailError.INVALID_FORMAT -> getString(R.string.error_email_invalid)
                null -> null
            }
            hasError = true
        }

        val passwordResult = Validators.validatePassword(password)
        if (!passwordResult.isValid) {
            binding.tilPassword.error = getString(R.string.error_password_too_short)
            hasError = true
        }

        if (isSignUpMode) {
            val confirmResult = Validators.validateConfirmPassword(password, confirm)
            if (!confirmResult.isValid) {
                binding.tilConfirmPassword.error = getString(R.string.error_password_mismatch)
                hasError = true
            }
        }

        if (hasError) return

        binding.btnSubmit.isEnabled = false
        val db = DatabaseHandler.getInstance(this)
        val prefs = Prefs(this)

        AppExecutors.diskIO.execute {
            if (isSignUpMode) {
                handleSignUp(db, prefs, email, password)
            } else {
                handleLogin(db, prefs, email, password)
            }
        }
    }

    private fun handleLogin(
        db: DatabaseHandler,
        prefs: Prefs,
        email: String,
        password: String
    ) {
        val user = db.findUserByEmail(email)
        val valid = user != null &&
            PasswordHasher.verifyPassword(password, user.salt, user.passwordHash)

        AppExecutors.runOnMain {
            if (isFinishing || isDestroyed) return@runOnMain
            binding.btnSubmit.isEnabled = true
            if (valid && user != null) {
                prefs.loggedInUserId = user.id
                completeAuthSuccess()
            } else {
                binding.tilPassword.error = getString(R.string.error_invalid_credentials)
            }
        }
    }

    private fun handleSignUp(
        db: DatabaseHandler,
        prefs: Prefs,
        email: String,
        password: String
    ) {
        val existing = db.findUserByEmail(email)
        if (existing != null) {
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                binding.btnSubmit.isEnabled = true
                binding.tilEmail.error = getString(R.string.error_email_taken)
            }
            return
        }

        val salt = PasswordHasher.generateSalt()
        val hash = PasswordHasher.hashPassword(password, salt)
        val newUserId = db.createUser(email = email, passwordHash = hash, salt = salt)

        AppExecutors.runOnMain {
            if (isFinishing || isDestroyed) return@runOnMain
            binding.btnSubmit.isEnabled = true
            if (newUserId > 0L) {
                prefs.loggedInUserId = newUserId
                completeAuthSuccess()
            } else {
                binding.tilEmail.error = getString(R.string.error_account_create_failed)
            }
        }
    }

    private fun completeAuthSuccess() {
        if (fromOnboarding) {
            startActivity(Intent(this, MainActivity::class.java))
        } else {
            setResult(RESULT_OK)
        }
        finish()
    }

    private fun continueAsGuest() {
        if (fromOnboarding) {
            Prefs(this).logout()
            startActivity(Intent(this, MainActivity::class.java))
        }
        finish()
    }

    companion object {
        const val EXTRA_FROM_ONBOARDING = "extra_from_onboarding"
        private const val STATE_SIGN_UP_MODE = "state_sign_up_mode"
    }
}
