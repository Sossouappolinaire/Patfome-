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
        card.addView(AuthUi.label(this, "Mot de passe"));
        password = AuthUi.input(this, "Votre mot de passe", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        card.addView(password);
        loginButton = Ui.button(this, "Se connecter", Ui.VERT_FONCE, v -> connecter());
        card.addView(loginButton);

        if (Build.VERSION.SDK_INT >= 28 && AuthStore.hasVerifiedEmail(this)
                && AuthStore.currentSession(this) != null) {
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
            Toast.makeText(this, "Saisissez votre e-mail et votre mot de passe.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!AuthStore.hasAccount(this)) {
            // Compte créé ailleurs (site web, autre téléphone) : aucun compte local ici. On se connecte au serveur
            // et, si l'e-mail et le mot de passe sont bons, le compte est recréé sur cet appareil.
            restaurer(adresse, secret);
            return;
        }
        if (!AuthStore.credentialsValid(this, adresse, secret)) {
            Toast.makeText(this, "E-mail ou mot de passe incorrect. Vérifiez vos informations ou inscrivez-vous.", Toast.LENGTH_LONG).show();
            return;
        }
        AuthStore.beginVerification(this, adresse, "login");
        setLoginLoading(true);
        SupabaseAuthClient.signIn(adresse, secret, new SupabaseAuthClient.Callback<SupabaseSession>() {
            @Override
            public void onSuccess(SupabaseSession session) {
                setLoginLoading(false);
                if (!AuthStore.completeVerification(AuthActivity.this, session)) {
                    AuthStore.clearPendingVerification(AuthActivity.this);
                    Toast.makeText(AuthActivity.this, "Impossible d'enregistrer la session sécurisée. Réessayez.", Toast.LENGTH_LONG).show();
                    return;
                }
                PsMirror.inscrire(AuthActivity.this, adresse, secret, AuthStore.nom(AuthActivity.this), AuthStore.prenom(AuthActivity.this));
                ouvrirAccueil();
            }

            @Override
            public void onError(String message) {
                setLoginLoading(false);
                AuthStore.clearPendingVerification(AuthActivity.this);
                Toast.makeText(AuthActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void restaurer(final String adresse, final String secret) {
        String prefixe = adresse.contains("@") ? adresse.substring(0, adresse.indexOf('@')) : adresse;
        if (!AuthStore.register(this, prefixe, "Utilisateur", adresse, secret, "")) {
            Toast.makeText(this, "Impossible de préparer le compte sur cet appareil.", Toast.LENGTH_LONG).show();
            return;
        }
        AuthStore.beginVerification(this, adresse, "register");
        setLoginLoading(true);
        SupabaseAuthClient.signIn(adresse, secret, new SupabaseAuthClient.Callback<SupabaseSession>() {
            @Override
            public void onSuccess(SupabaseSession session) {
                setLoginLoading(false);
                if (!AuthStore.completeVerification(AuthActivity.this, session)) {
                    AuthStore.clearPendingVerification(AuthActivity.this);
                    Toast.makeText(AuthActivity.this, "Impossible d'enregistrer la session sécurisée. Réessayez.", Toast.LENGTH_LONG).show();
                    return;
                }
                PsMirror.inscrire(AuthActivity.this, adresse, secret, AuthStore.nom(AuthActivity.this), AuthStore.prenom(AuthActivity.this));
                ouvrirAccueil();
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
                                        "Connectez-vous d'abord avec votre mot de passe.",
                                        Toast.LENGTH_LONG).show();
                            }
                        }

                        @Override
                        public void onAuthenticationError(int errorCode, CharSequence errString) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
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
            loginButton.setText(loading ? "Connexion…" : "Se connecter");
        }
        if (email != null) email.setEnabled(!loading);
        if (password != null) password.setEnabled(!loading);
    }

    private void ouvrirAccueil() {
        if (homeOpened) return;
        homeOpened = true;
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
