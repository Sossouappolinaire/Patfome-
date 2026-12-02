package bj.formation;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Button;
import android.text.InputFilter;

/** Écran de vérification du code OTP envoyé par Supabase Auth. */
public class VerifyActivity extends Activity {

    private EditText code;
    private Button verifyButton;
    private TextView resendLink;
    private String flow;
    private String email;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        flow = getIntent().getStringExtra("flow");
        email = getIntent().getStringExtra("email");
        if (email == null || email.trim().isEmpty()) email = AuthStore.pendingEmail(this);
        if (flow == null || flow.trim().isEmpty()) flow = AuthStore.pendingFlow(this);
        if (email == null || email.trim().isEmpty() || flow == null || flow.trim().isEmpty()) {
            Toast.makeText(this, "La demande de vérification a expiré. Recommencez.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        afficherVerification();
    }

    private void afficherVerification() {
        ScrollView scroll = AuthUi.page(this);
        LinearLayout root = AuthUi.column(this, 24);
        root.setGravity(Gravity.CENTER);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int padding = Ui.dp(this, 24);
        card.setPadding(padding, Ui.dp(this, 28), padding, Ui.dp(this, 24));
        card.setBackground(Ui.forme(this, Color.parseColor("#2C303B"), 0, 18));

        TextView icon = Ui.text(this, "✉", 38, Color.WHITE, true);
        icon.setGravity(Gravity.CENTER);
        card.addView(icon);
        TextView title = AuthUi.heading(this, "VÉRIFICATION OTP", 21);
        title.setTextColor(Color.parseColor("#74E46A"));
        title.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        card.addView(title);

        TextView description = AuthUi.note(this,
                "Saisissez le code à 6 chiffres envoyé à " + email + " pour "
                        + ("register".equals(flow) ? "confirmer votre inscription." : "continuer votre connexion."));
        description.setTextColor(Color.parseColor("#E3E7EE"));
        card.addView(description);

        code = AuthUi.input(this, "Code à 6 chiffres", InputType.TYPE_CLASS_NUMBER);
        code.setGravity(Gravity.CENTER);
        code.setTextSize(22);
        code.setLetterSpacing(0.35f);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        LinearLayout.LayoutParams codeLp = (LinearLayout.LayoutParams) code.getLayoutParams();
        codeLp.setMargins(0, Ui.dp(this, 22), 0, Ui.dp(this, 14));
        card.addView(code);

        verifyButton = Ui.button(this, "Vérifier le code", Color.parseColor("#55B94D"), v -> verifier());
        card.addView(verifyButton);

        resendLink = AuthUi.link(this, "Vous n'avez pas reçu le code ?  Renvoyer", v -> renvoyer());
        resendLink.setTextColor(Color.WHITE);
        card.addView(resendLink);

        TextView warning = AuthUi.note(this,
                "Le code est envoyé par Supabase. Votre profil et votre photo restent sur cet appareil.");
        warning.setTextColor(Color.parseColor("#C3C8D0"));
        warning.setPadding(0, Ui.dp(this, 12), 0, 0);
        card.addView(warning);
        root.addView(card);

        scroll.addView(root);
        setContentView(scroll);
        getWindow().setStatusBarColor(Color.parseColor("#2C303B"));
        getWindow().setNavigationBarColor(Color.parseColor("#2C303B"));
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(0);
    }

    private void verifier() {
        String value = code.getText().toString().trim();
        if (value.length() != 6) {
            code.setError("Saisissez les 6 chiffres.");
            code.requestFocus();
            return;
        }
        setVerificationLoading(true);
        SupabaseAuthClient.verifyEmailOtp(email, value,
                new SupabaseAuthClient.Callback<SupabaseSession>() {
            @Override
            public void onSuccess(SupabaseSession session) {
                setVerificationLoading(false);
                if (!AuthStore.completeVerification(VerifyActivity.this, session)) {
                    code.setError("Impossible d'enregistrer la session sécurisée. Recommencez la vérification.");
                    AuthStore.clearPendingVerification(VerifyActivity.this);
                    return;
                }
                Toast.makeText(VerifyActivity.this, "Adresse vérifiée. Bienvenue !", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(VerifyActivity.this, MainActivity.class));
                finish();
            }

            @Override
            public void onError(String message) {
                setVerificationLoading(false);
                code.setError(message);
            }
        });
    }

    private void renvoyer() {
        if (email == null || email.trim().isEmpty() || flow == null || flow.trim().isEmpty()) {
            Toast.makeText(this, "La demande a expiré. Recommencez la connexion ou l'inscription.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setResendLoading(true);
        SupabaseAuthClient.sendEmailOtp(email, true, new SupabaseAuthClient.Callback<Void>() {
            @Override
            public void onSuccess(Void ignored) {
                setResendLoading(false);
                code.setText("");
                Toast.makeText(VerifyActivity.this, "Un nouveau code a été envoyé.", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                setResendLoading(false);
                Toast.makeText(VerifyActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setVerificationLoading(boolean loading) {
        verifyButton.setEnabled(!loading);
        verifyButton.setText(loading ? "Vérification…" : "Vérifier le code");
        code.setEnabled(!loading);
        resendLink.setEnabled(!loading);
    }

    private void setResendLoading(boolean loading) {
        resendLink.setEnabled(!loading);
        verifyButton.setEnabled(!loading);
        if (loading) resendLink.setText("Envoi du code…");
        else resendLink.setText("Vous n'avez pas reçu le code ?  Renvoyer");
    }
}
