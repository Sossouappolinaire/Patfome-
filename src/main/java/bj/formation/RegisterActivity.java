package bj.formation;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.Patterns;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Button;
import android.widget.ProgressBar;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Inscription locale à la formation Android. */
public class RegisterActivity extends Activity {

    private static final int CHOISIR_PHOTO = 21;
    private EditText nom;
    private EditText prenom;
    private EditText email;
    private EditText password;
    private EditText confirmation;
    private ImageView avatar;
    private TextView photoAide;
    private Button createButton;
    private ProgressBar createBar;
    private String photoUri = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        afficherInscription();
    }

    private void afficherInscription() {
        ScrollView scroll = AuthUi.page(this);
        LinearLayout root = AuthUi.column(this, 22);

        TextView retour = AuthUi.link(this, "‹  Retour à la connexion", v -> finish());
        retour.setGravity(Gravity.START);
        root.addView(retour);
        root.addView(AuthUi.heading(this, "Créer un compte", 25));
        TextView sousTitre = AuthUi.note(this, "Inscrivez-vous pour suivre votre progression et vos cours.");
        sousTitre.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 16));
        root.addView(sousTitre);

        LinearLayout card = AuthUi.card(this);

        LinearLayout photoRow = new LinearLayout(this);
        photoRow.setOrientation(LinearLayout.VERTICAL);
        photoRow.setGravity(Gravity.CENTER);
        int avatarSize = Ui.dp(this, 92);
        avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackground(Ui.forme(this, Ui.JAUNE_CLAIR, Ui.BORDURE, 48));
        avatar.setClipToOutline(true);
        avatar.setImageResource(android.R.drawable.ic_menu_camera);
        photoRow.addView(avatar, new LinearLayout.LayoutParams(avatarSize, avatarSize));
        photoAide = AuthUi.note(this, "Photo de profil (facultative)");
        photoAide.setPadding(0, Ui.dp(this, 6), 0, 0);
        photoRow.addView(photoAide);
        TextView choisir = AuthUi.link(this, "Ajouter une photo", v -> choisirPhoto());
        choisir.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        photoRow.addView(choisir);
        card.addView(photoRow);

        nom = champ(card, "Nom", "Votre nom", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        prenom = champ(card, "Prénom", "Votre prénom", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        email = champ(card, "Adresse e-mail", "exemple@email.com",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password = champ(card, "Mot de passe", "Au moins 6 caractères",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirmation = champ(card, "Confirmer le mot de passe", "Saisissez-le une seconde fois",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        card.addView(AuthUi.label(this, "Type de formation"));
        card.addView(optionFormation("📱  Formation Android", true, "Disponible dans ce projet"));
        card.addView(optionFormation("💻  Formation développeur web", false, "Bientôt disponible"));
        card.addView(optionFormation("🤖  Création de bots Telegram", false, "Bientôt disponible"));
        TextView biometrie = AuthUi.note(this,
                "L'empreinte utilise celle déjà enregistrée dans les réglages de votre téléphone. Elle pourra servir à la prochaine connexion.");
        biometrie.setGravity(Gravity.START);
        biometrie.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(biometrie);
        root.addView(card);

        TextView consent = AuthUi.note(this,
                "Après l'inscription, un paiement unique donne accès à tous les cours.");
        consent.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 4));
        root.addView(consent);
        createButton = Ui.button(this, "Créer mon compte", Ui.VERT_FONCE, v -> inscrire());
        root.addView(createButton);
        createBar = Ui.barre(this);
        root.addView(createBar);
        root.addView(AuthUi.link(this, "J'ai déjà un compte · Se connecter", v -> finish()));

        scroll.addView(root);
        setContentView(scroll);
        getWindow().setStatusBarColor(Ui.FOND);
        getWindow().setNavigationBarColor(Ui.FOND);
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private EditText champ(LinearLayout card, String label, String hint, int type) {
        card.addView(AuthUi.label(this, label));
        EditText field = AuthUi.input(this, hint, type);
        card.addView(field);
        return field;
    }

    private LinearLayout optionFormation(String title, boolean active, String status) {
        LinearLayout option = new LinearLayout(this);
        option.setOrientation(LinearLayout.VERTICAL);
        option.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        option.setBackground(Ui.forme(this, active ? Ui.JAUNE_CLAIR : Color.WHITE,
                active ? Ui.VERT_FONCE : Ui.BORDURE, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        option.setLayoutParams(lp);
        option.addView(Ui.text(this, title, 15, Ui.TEXTE, true));
        TextView state = Ui.text(this, status, 12, active ? Ui.VERT_FONCE : Ui.GRIS, false);
        state.setPadding(0, Ui.dp(this, 3), 0, 0);
        option.addView(state);
        if (!active) {
            option.setAlpha(0.7f);
            option.setOnClickListener(v -> Toast.makeText(this,
                    "Cette formation n'est pas incluse dans la version Android actuelle.",
                    Toast.LENGTH_SHORT).show());
        }
        return option;
    }

    private void choisirPhoto() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, CHOISIR_PHOTO);
        } catch (Exception ignored) {
            Toast.makeText(this, "Impossible d'ouvrir la galerie.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != CHOISIR_PHOTO || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri sourceUri = data.getData();
        try {
            File folder = new File(getFilesDir(), "Formation IA");
            if (!folder.exists() && !folder.mkdirs()) throw new IllegalStateException("Dossier indisponible");
            File photoFile = new File(folder, "photo_profil.jpg");
            try (InputStream input = getContentResolver().openInputStream(sourceUri);
                 FileOutputStream output = new FileOutputStream(photoFile)) {
                if (input == null) throw new IllegalStateException("Photo inaccessible");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            Uri localUri = Uri.fromFile(photoFile);
            photoUri = localUri.toString();
            avatar.setImageURI(localUri);
            photoAide.setText("Photo sélectionnée ✓");
        } catch (Exception ignored) {
            photoUri = "";
            Toast.makeText(this, "La photo n'a pas pu être copiée dans le dossier privé Formation IA.", Toast.LENGTH_LONG).show();
        }
    }

    private void inscrire() {
        String nomTexte = nom.getText().toString().trim();
        String prenomTexte = prenom.getText().toString().trim();
        String emailTexte = email.getText().toString().trim();
        String secret = password.getText().toString();
        String secretConfirmation = confirmation.getText().toString();

        if (nomTexte.isEmpty() || prenomTexte.isEmpty() || emailTexte.isEmpty()
                || secret.isEmpty() || secretConfirmation.isEmpty()) {
            erreur("Complétez tous les champs obligatoires.");
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(emailTexte).matches()) {
            email.setError("Saisissez une adresse e-mail valide.");
            email.requestFocus();
            return;
        }
        if (secret.length() < 6) {
            password.setError("Utilisez au moins 6 caractères.");
            password.requestFocus();
            return;
        }
        if (!secret.equals(secretConfirmation)) {
            confirmation.setError("Les deux valeurs ne correspondent pas.");
            confirmation.requestFocus();
            return;
        }
        if (AuthStore.hasAccount(this)) {
            erreur("Un compte est déjà enregistré sur cet appareil. Connectez-vous plutôt.");
            return;
        }
        if (!AuthStore.register(this, nomTexte, prenomTexte, emailTexte, secret, photoUri)) {
            erreur("Le compte n'a pas pu être créé.");
            return;
        }
        AuthStore.beginVerification(this, emailTexte, "register");
        setRegistrationLoading(true);
        SupabaseAuthClient.signUp(emailTexte, secret, new SupabaseAuthClient.Callback<SupabaseSession>() {
            @Override
            public void onSuccess(SupabaseSession session) {
                if (!AuthStore.completeVerification(RegisterActivity.this, session)) {
                    setRegistrationLoading(false);
                    AuthStore.clearPendingVerification(RegisterActivity.this);
                    erreur("Impossible d'enregistrer la session sécurisée. Réessayez.");
                    return;
                }
                ProfilSync.sync(RegisterActivity.this);
                Toast.makeText(RegisterActivity.this, "Compte créé. Bienvenue !", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(RegisterActivity.this, MainActivity.class));
                finish();
            }

            @Override
            public void onError(String message) {
                setRegistrationLoading(false);
                AuthStore.clearPendingVerification(RegisterActivity.this);
                erreur(message);
            }
        });
    }

    private void setRegistrationLoading(boolean loading) {
        Ui.occupe(createButton, createBar, loading, "Créer mon compte", "Création du compte…");
        for (EditText f : new EditText[]{nom, prenom, email, password, confirmation}) {
            if (f != null) f.setEnabled(!loading);
        }
    }

    private void erreur(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
