package bj.formation;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.hardware.biometrics.BiometricPrompt;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Button;

/** Écran de connexion de Formation Mobile. */
public class AuthActivity extends Activity {

    private EditText email;
    private EditText password;
    private Button loginButton;
    private boolean homeOpened;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (AuthStore.isConnected(this)) {
            ouvrirAccueil();
            return;
        }
        afficherConnexion();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (AuthStore.isConnected(this)) ouvrirAccueil();
    }

    private void afficherConnexion() {
        ScrollView scroll = AuthUi.page(this);
        LinearLayout root = AuthUi.column(this, 24);

        TextView mark = Ui.pastille(this, "🎓", 76, Ui.JAUNE, 0);
        LinearLayout.LayoutParams markLp = (LinearLayout.LayoutParams) mark.getLayoutParams();
        markLp.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 12));
        root.addView(mark);
        root.addView(AuthUi.heading(this, "FORMATION MOBILE", 23));
        TextView sousTitre = AuthUi.note(this, "Connectez-vous pour retrouver votre progression Android.");
        sousTitre.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 16));
        root.addView(sousTitre);

        LinearLayout card = AuthUi.card(this);
        card.addView(AuthUi.heading(this, "Connexion", 22));
        card.addView(AuthUi.label(this, "Adresse e-mail"));
        email = AuthUi.input(this, "exemple@email.com", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        card.addView(email);
        card.addView(AuthUi.label(this, "PIN ou mot de passe"));
        password = AuthUi.input(this, "Votre PIN ou mot de passe", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        card.addView(password);
        loginButton = Ui.button(this, "Se connecter", Ui.VERT_FONCE, v -> connecter());
        card.addView(loginButton);
        TextView otpInfo = AuthUi.note(this, "Après vérification du PIN, un code de confirmation sera envoyé par e-mail.");
        otpInfo.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), 0);
        card.addView(otpInfo);

        if (Build.VERSION.SDK_INT >= 28 && AuthStore.hasVerifiedEmail(this)) {
            card.addView(Ui.button(this, "🔒 Continuer avec l'empreinte digitale", Ui.BLEU_FONCE,
                    v -> connexionBiometrique()));
        }
        root.addView(card);

        TextView inscription = AuthUi.link(this, "Nouveau ici ?  S'inscrire", v ->
                startActivity(new Intent(this, RegisterActivity.class)));
        inscription.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
        root.addView(inscription);

        if (!AuthStore.hasAccount(this)) {
            root.addView(AuthUi.note(this, "Créez votre compte pour commencer la formation Android."));
        }
        scroll.addView(root);
        setContentView(scroll);
        getWindow().setStatusBarColor(Ui.FOND);
        getWindow().setNavigationBarColor(Ui.FOND);
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private void connecter() {
        String adresse = email.getText().toString().trim();
        String secret = password.getText().toString();
        if (adresse.isEmpty() || secret.isEmpty()) {
            Toast.makeText(this, "Saisissez votre e-mail et votre PIN ou mot de passe.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!AuthStore.credentialsValid(this, adresse, secret)) {
            Toast.makeText(this, "Identifiants incorrects. Vérifiez vos informations ou inscrivez-vous.", Toast.LENGTH_LONG).show();
            return;
        }
        AuthStore.beginVerification(this, adresse, "login");
        setLoginLoading(true);
        SupabaseAuthClient.sendEmailOtp(adresse, true, new SupabaseAuthClient.Callback<Void>() {
            @Override
            public void onSuccess(Void ignored) {
                setLoginLoading(false);
                ouvrirVerification(adresse, "login");
            }

            @Override
            public void onError(String message) {
                setLoginLoading(false);
                AuthStore.clearPendingVerification(AuthActivity.this);
                Toast.makeText(AuthActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void connexionBiometrique() {
        if (!AuthStore.hasAccount(this)) {
            Toast.makeText(this, "Créez d'abord votre compte avec un PIN ou un mot de passe.", Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT < 28) return;
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("Connexion à Formation Mobile")
                    .setSubtitle("Confirmez avec une empreinte enregistrée sur cet appareil.")
                    .setNegativeButton("Utiliser mon mot de passe", getMainExecutor(),
                            (dialog, which) -> {})
                    .build();
            prompt.authenticate(new CancellationSignal(), getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            if (AuthStore.markConnected(AuthActivity.this)) {
                                ouvrirAccueil();
                            } else {
                                Toast.makeText(AuthActivity.this,
                                        "Confirmez d'abord votre adresse e-mail avec un code OTP.",
                                        Toast.LENGTH_LONG).show();
                            }
                        }

                        @Override
                        public void onAuthenticationError(int errorCode, CharSequence errString) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    && errorCode != BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON) {
                                Toast.makeText(AuthActivity.this, errString, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
        } catch (Exception ignored) {
            Toast.makeText(this, "L'empreinte digitale n'est pas disponible sur cet appareil.", Toast.LENGTH_LONG).show();
        }
    }

    private void setLoginLoading(boolean loading) {
        if (loginButton != null) {
            loginButton.setEnabled(!loading);
            loginButton.setText(loading ? "Envoi du code…" : "Se connecter");
        }
        if (email != null) email.setEnabled(!loading);
        if (password != null) password.setEnabled(!loading);
    }

    private void ouvrirVerification(String adresse, String flow) {
        Intent intent = new Intent(this, VerifyActivity.class);
        intent.putExtra("flow", flow);
        intent.putExtra("email", adresse);
        startActivity(intent);
        finish();
    }

    private void ouvrirAccueil() {
        if (homeOpened) return;
        homeOpened = true;
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
