package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.MainActivity;
import com.example.myapplication.R;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.UserEntity;
import com.example.myapplication.util.SessionManager;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LoginActivity extends AppCompatActivity {

    private TabLayout tabLayout;
    private TextInputLayout tilDisplayName, tilUsername, tilPassword, tilConfirmPassword;
    private TextInputEditText etDisplayName, etUsername, etPassword, etConfirmPassword;
    private MaterialButton btnAction;
    private MaterialButton btnGoogle;
    private TextView tvError;

    private boolean isLoginMode = true;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private AppDatabase db;
    private SessionManager sessionManager;
    private FirebaseAuth firebaseAuth;
    private DatabaseReference usersRef;
    private GoogleSignInClient googleSignInClient;
    private ActivityResultLauncher<Intent> googleSignInLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        db = AppDatabase.getInstance(this);
        sessionManager = SessionManager.getInstance(this);
        firebaseAuth = FirebaseAuth.getInstance();
        usersRef = FirebaseDatabase.getInstance().getReference("users");

        boolean forceGooglePicker = getIntent() != null && getIntent().getBooleanExtra("force_google_account_picker", false);

        if (forceGooglePicker) {
            firebaseAuth.signOut();
            GoogleSignIn.getClient(this, new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestEmail()
                    .build()).signOut();
            sessionManager.clearSession();
        }

        if (firebaseAuth.getCurrentUser() != null && sessionManager.isLoggedIn()) {
            goToMain();
            return;
        }
        if (firebaseAuth.getCurrentUser() != null && !sessionManager.isLoggedIn()) {
            firebaseAuth.signOut();
        }

        setContentView(R.layout.activity_login);
        initViews();
        setupGoogleSignIn();
        setupTabs();
        setupButton();
    }

    private void initViews() {
        tabLayout          = findViewById(R.id.tab_layout);
        tilDisplayName     = findViewById(R.id.til_display_name);
        tilUsername        = findViewById(R.id.til_username);
        tilPassword        = findViewById(R.id.til_password);
        tilConfirmPassword = findViewById(R.id.til_confirm_password);
        etDisplayName      = findViewById(R.id.et_display_name);
        etUsername         = findViewById(R.id.et_username);
        etPassword         = findViewById(R.id.et_password);
        etConfirmPassword  = findViewById(R.id.et_confirm_password);
        btnAction          = findViewById(R.id.btn_action);
        btnGoogle          = findViewById(R.id.btn_google);
        tvError            = findViewById(R.id.tv_error);
    }

    private void setupGoogleSignIn() {
        GoogleSignInOptions.Builder builder = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail();

        int webClientIdRes = getResources().getIdentifier("default_web_client_id", "string", getPackageName());
        if (webClientIdRes != 0) {
            builder.requestIdToken(getString(webClientIdRes));
        }

        GoogleSignInOptions gso = builder.build();
        googleSignInClient = GoogleSignIn.getClient(this, gso);
        googleSignInLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        setLoading(false);
                        showError("No se pudo completar el inicio con Google.");
                        return;
                    }

                    Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(result.getData());
                    handleGoogleSignInResult(task);
                }
        );

        if (btnGoogle != null) {
            btnGoogle.setOnClickListener(v -> {
                clearErrors();
                setLoading(true);
                googleSignInClient.signOut().addOnCompleteListener(this, task -> {
                    Intent signInIntent = googleSignInClient.getSignInIntent();
                    googleSignInLauncher.launch(signInIntent);
                });
            });
        }
    }

    private void setupTabs() {
        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                isLoginMode = (tab.getPosition() == 0);
                updateMode();
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    private void updateMode() {
        clearErrors();
        if (isLoginMode) {
            tilDisplayName.setVisibility(View.GONE);
            tilConfirmPassword.setVisibility(View.GONE);
            btnAction.setText("Iniciar Sesión");
        } else {
            tilDisplayName.setVisibility(View.VISIBLE);
            tilConfirmPassword.setVisibility(View.VISIBLE);
            btnAction.setText("Crear Cuenta");
        }
    }

    private void setupButton() {
        btnAction.setOnClickListener(v -> {
            if (isLoginMode) performLogin();
            else performRegister();
        });
    }

    private void performLogin() {
        clearErrors();
        String username = getText(etUsername);
        String password = getText(etPassword);

        if (username.isEmpty()) { tilUsername.setError("Ingresa tu usuario o correo"); return; }
        if (password.isEmpty()) { tilPassword.setError("Ingresa tu contraseña"); return; }

        setLoading(true);
        executor.execute(() -> {
            runOnUiThread(() -> {
                String sanitizedUsername = sanitizeUsername(username);
                String loginEmail = buildLoginEmail(sanitizedUsername);
                firebaseAuth.signInWithEmailAndPassword(loginEmail, password)
                        .addOnCompleteListener(this, task -> {
                            if (!task.isSuccessful()) {
                                if (looksLikeEmail(username)) {
                                    firebaseAuth.signInWithEmailAndPassword(username.trim(), password)
                                            .addOnCompleteListener(this, fallbackTask -> {
                                                if (!fallbackTask.isSuccessful()) {
                                                    setLoading(false);
                                                    showError("No se pudo iniciar sesión. Verifica usuario y contraseña.");
                                                    return;
                                                }
                                                handleSuccessfulAuth(fallbackTask.getResult().getUser());
                                            });
                                    return;
                                }

                                setLoading(false);
                                showError("No se pudo iniciar sesión. Verifica usuario y contraseña.");
                                return;
                            }
                            FirebaseUser firebaseUser = task.getResult().getUser();
                            handleSuccessfulAuth(firebaseUser);
                        });
            });
        });
    }

    private void performRegister() {
        clearErrors();
        String displayName      = getText(etDisplayName);
        String userInput        = getText(etUsername);
        String password         = getText(etPassword);
        String confirmPassword  = getText(etConfirmPassword);

        if (displayName.isEmpty())  { tilDisplayName.setError("Ingresa tu nombre"); return; }
        if (userInput.isEmpty())    { tilUsername.setError("Ingresa tu correo o usuario"); return; }

        if (looksLikeEmail(userInput)) {
            if (!isValidEmail(userInput)) {
                tilUsername.setError("Introduce un correo válido");
                return;
            }
        } else if (userInput.length() < 3) {
            tilUsername.setError("Mínimo 3 caracteres");
            return;
        }

        if (password.isEmpty())     { tilPassword.setError("Ingresa una contraseña"); return; }
        if (password.length() < 6)  { tilPassword.setError("Mínimo 6 caracteres"); return; }
        if (!password.equals(confirmPassword)) {
            tilConfirmPassword.setError("Las contraseñas no coinciden");
            return;
        }

        setLoading(true);
        String sanitizedUsername = sanitizeUsername(userInput);
        String registerEmail = looksLikeEmail(userInput)
                ? userInput.trim()
                : buildLoginEmail(sanitizedUsername);

        firebaseAuth.createUserWithEmailAndPassword(registerEmail, password)
                .addOnCompleteListener(this, task -> {
                    if (!task.isSuccessful()) {
                        setLoading(false);
                        showError("No se pudo crear la cuenta. El correo o usuario puede estar en uso.");
                        return;
                    }

                    FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                    if (firebaseUser == null) {
                        setLoading(false);
                        showError("Cuenta creada, pero no se pudo iniciar sesión.");
                        return;
                    }

                    UserProfileChangeRequest profileUpdates = new UserProfileChangeRequest.Builder()
                            .setDisplayName(displayName)
                            .build();

                    firebaseUser.updateProfile(profileUpdates)
                            .addOnCompleteListener(profileTask -> {
                                DatabaseReference profileRef = usersRef.child(firebaseUser.getUid()).child("profile");
                                profileRef.child("username").setValue(sanitizedUsername);
                                profileRef.child("displayName").setValue(displayName);
                                profileRef.child("email").setValue(firebaseUser.getEmail());
                                profileRef.child("createdAt").setValue(System.currentTimeMillis());

                                persistLocalSession(firebaseUser.getUid(), sanitizedUsername, displayName);
                            });
                });
    }

    private boolean isValidEmail(String value) {
        return value != null && value.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    }

    private void handleSuccessfulAuth(FirebaseUser firebaseUser) {
        if (firebaseUser == null) {
            setLoading(false);
            showError("Error de autenticación. Intenta de nuevo.");
            return;
        }

        String displayName = firebaseUser.getDisplayName();
        String username = sanitizeUsername(
                firebaseUser.getEmail() != null ? firebaseUser.getEmail().split("@")[0] : "usuario"
        );

        if (displayName == null || displayName.trim().isEmpty()) {
            displayName = username;
        }

        persistLocalSession(firebaseUser.getUid(), username, displayName);
    }

    private void handleGoogleSignInResult(Task<GoogleSignInAccount> task) {
        try {
            GoogleSignInAccount account = task.getResult(ApiException.class);
            if (account == null) {
                setLoading(false);
                showError("No se pudo obtener la cuenta de Google.");
                return;
            }

            String idToken = account.getIdToken();
            if (idToken == null || idToken.trim().isEmpty()) {
                setLoading(false);
                showError("Google no devolvió un token válido.");
                return;
            }

            AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
            firebaseAuth.signInWithCredential(credential)
                    .addOnCompleteListener(this, authTask -> {
                        if (!authTask.isSuccessful()) {
                            setLoading(false);
                            showError("No se pudo iniciar sesión con Google.");
                            return;
                        }

                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser == null) {
                            setLoading(false);
                            showError("La sesión de Google no quedó activa.");
                            return;
                        }

                        String email = firebaseUser.getEmail() != null ? firebaseUser.getEmail() : "google.user";
                        String username = sanitizeUsername(email.contains("@") ? email.substring(0, email.indexOf('@')) : email);
                        String displayName = firebaseUser.getDisplayName();
                        if (displayName == null || displayName.trim().isEmpty()) {
                            displayName = username;
                        }

                        persistLocalSession(firebaseUser.getUid(), username, displayName);
                    });
        } catch (ApiException e) {
            setLoading(false);
            showError("Error al iniciar con Google: " + e.getStatusCode());
        }
    }

    private String sanitizeUsername(String username) {
        String trimmed = username == null ? "" : username.trim();
        String cleaned = trimmed.replaceAll("[^a-zA-Z0-9._-]", "");
        return cleaned.isEmpty() ? "usuario" : cleaned.toLowerCase();
    }

    private boolean looksLikeEmail(String value) {
        return value != null && value.contains("@") && value.contains(".");
    }

    private String buildLoginEmail(String username) {
        String clean = sanitizeUsername(username);
        if (looksLikeEmail(clean)) {
            return clean;
        }
        return clean + "@inventario.app";
    }

    private void persistLocalSession(String firebaseUid, String username, String displayName) {
        executor.execute(() -> {
            UserEntity localUser = db.userDao().getUserByUsername(username);
            int localUserId;
            if (localUser == null) {
                UserEntity newUser = new UserEntity();
                newUser.setUsername(username);
                newUser.setDisplayName(displayName);
                newUser.setPasswordHash("FIREBASE_AUTH");
                long newId = db.userDao().insertUser(newUser);
                localUserId = (int) newId;
            } else {
                localUserId = localUser.getId();
                db.userDao().updateDisplayName(username, displayName);
            }

            int sessionLocalUserId = localUserId > 0 ? localUserId : 1;

            runOnUiThread(() -> {
                setLoading(false);
                sessionManager.saveSession(sessionLocalUserId, firebaseUid, username, displayName);
                goToMain();
            });
        });
    }

    private void goToMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private String getText(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    private void showError(String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    private void clearErrors() {
        tvError.setVisibility(View.GONE);
        tilDisplayName.setError(null);
        tilUsername.setError(null);
        tilPassword.setError(null);
        tilConfirmPassword.setError(null);
    }

    private void setLoading(boolean loading) {
        btnAction.setEnabled(!loading);
        btnGoogle.setEnabled(!loading);
        if (loading) {
            btnAction.setText("Por favor espera...");
            btnGoogle.setText("Conectando...");
        } else {
            btnAction.setText(isLoginMode ? "Iniciar Sesión" : "Crear Cuenta");
            btnGoogle.setText("Continuar con Google");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}

