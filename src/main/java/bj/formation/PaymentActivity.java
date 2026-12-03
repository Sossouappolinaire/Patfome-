package bj.formation;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Paiement obligatoire (Mobile Money Bénin) pour débloquer les cours. */
public class PaymentActivity extends Activity {

    private static final long INTERVALLE_MS = 5_000L;
    private static final int ESSAIS_MAX = 40; // ≈ 3 min 20

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private Countries.Country pays = Countries.byIso("BJ");
    private String operateur = "";
    private String recepteur = "";
    private TextView paysBouton;
    private TextView montantVue;
    private TextView indicatif;
    private LinearLayout operateursBox;
    private int jetonOperateurs = 0;
    private EditText numero;
    private Button payer;
    private android.widget.ProgressBar payerBar;
    private TextView etat;
    private String reference;
    private int essais;
    private boolean ferme;
    private long prix = 0;
    private JSONArray receveurs = new JSONArray();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AuthStore.isConnected(this)) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        ScrollView scroll = AuthUi.page(this);
        root = AuthUi.column(this, 22);
        scroll.addView(root);
        setContentView(scroll);
        getWindow().setStatusBarColor(Ui.FOND);
        getWindow().setNavigationBarColor(Ui.FOND);
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        charger();
    }

    @Override
    protected void onDestroy() {
        ferme = true;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true); // pas de retour vers les cours tant que ce n'est pas payé
    }

    private void charger() {
        root.removeAllViews();
        root.addView(AuthUi.heading(this, "Débloquer la formation", 23));
        TextView attente = AuthUi.note(this, "Vérification de votre accès…");
        attente.setPadding(0, Ui.dp(this, 20), 0, 0);
        root.addView(attente);
        root.addView(Ui.roue(this));
        try {
            Paiement.appeler(this, new JSONObject().put("action", "config"), new Paiement.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    if (ferme) return;
                    if (data.optBoolean("paid", false)) { acces(data.optBoolean("admin", false)); return; }
                    prix = data.optLong("price", 0);
                    JSONArray r = data.optJSONArray("receivers");
                    receveurs = r == null ? new JSONArray() : r;
                    formulaire();
                }

                @Override
                public void onError(String message) {
                    if (ferme) return;
                    erreurChargement(message);
                }
            });
        } catch (Exception e) {
            erreurChargement("Impossible de contacter le serveur.");
        }
    }

    private void erreurChargement(String message) {
        root.removeAllViews();
        root.addView(AuthUi.heading(this, "Débloquer la formation", 23));
        TextView m = AuthUi.note(this, message);
        m.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 12));
        root.addView(m);
        root.addView(Ui.button(this, "Réessayer", Ui.VERT_FONCE, v -> charger()));
        root.addView(AuthUi.link(this, "Se déconnecter", v -> deconnecter()));
    }

    private void formulaire() {
        root.removeAllViews();
        root.addView(Ui.pastille(this, "🔓", 70, Ui.JAUNE, 0));
        TextView titre = AuthUi.heading(this, "Débloquer la formation", 23);
        titre.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        root.addView(titre);
        root.addView(AuthUi.note(this, "Un seul paiement par Mobile Money donne accès à tous les cours."));

        LinearLayout card = AuthUi.card(this);
        montantVue = Ui.text(this, prix + " FCFA", 26, Ui.VERT_FONCE, true);
        montantVue.setGravity(Gravity.CENTER);
        card.addView(montantVue);

        card.addView(AuthUi.label(this, "Votre pays"));
        paysBouton = Ui.text(this, "", 15, Ui.TEXTE, true);
        paysBouton.setPadding(Ui.dp(this, 15), Ui.dp(this, 14), Ui.dp(this, 15), Ui.dp(this, 14));
        paysBouton.setBackground(Ui.forme(this, Color.WHITE, Ui.BORDURE, 14));
        paysBouton.setOnClickListener(v -> choisirPays());
        card.addView(paysBouton);

        card.addView(AuthUi.label(this, "Votre réseau Mobile Money"));
        operateursBox = new LinearLayout(this);
        operateursBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(operateursBox);

        card.addView(AuthUi.label(this, "Votre numéro (celui qui paie)"));
        indicatif = AuthUi.note(this, "");
        indicatif.setGravity(Gravity.START);
        card.addView(indicatif);
        numero = AuthUi.input(this, "Numéro Mobile Money", InputType.TYPE_CLASS_PHONE);
        card.addView(numero);

        // Le paiement est toujours reçu sur MTN Bénin (numéro fixé côté serveur, formation_config.mtn_phone).
        String telMtn = "0167924076";
        for (int j = 0; j < receveurs.length(); j++) {
            JSONObject o = receveurs.optJSONObject(j);
            if (o != null && "mtn".equals(o.optString("id")) && !o.optString("phone").isEmpty()) telMtn = o.optString("phone");
        }
        card.addView(AuthUi.label(this, "Le paiement est reçu sur"));
        card.addView(AuthUi.note(this, "🇧🇯 MTN Bénin  +229 " + telMtn));

        payer = Ui.button(this, "Payer", Ui.VERT_FONCE, v -> lancer());
        card.addView(payer);
        payerBar = Ui.barre(this);
        card.addView(payerBar);
        etat = AuthUi.note(this, "Vous recevrez une demande de confirmation sur votre téléphone.");
        etat.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(etat);
        root.addView(card);

        root.addView(AuthUi.link(this, "J'ai déjà payé · Vérifier mon accès", v -> charger()));
        root.addView(AuthUi.link(this, "Se déconnecter", v -> deconnecter()));
        recepteur = "mtn";
        appliquerPays();
    }

    private void choisirPays() {
        final java.util.List<Countries.Country> liste = new java.util.ArrayList<>(Countries.FEATURED);
        for (Countries.Country c : Countries.ALL) if (!Countries.FEATURED.contains(c)) liste.add(c);
        final String[] noms = new String[liste.size()];
        for (int i = 0; i < noms.length; i++) {
            Countries.Country c = liste.get(i);
            noms[i] = c.flag() + "  " + c.name + "  (+" + c.dial + ")";
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Votre pays")
                .setItems(noms, (d, which) -> {
                    pays = liste.get(which);
                    appliquerPays();
                })
                .show();
    }

    /** Affiche le pays choisi, recharge les réseaux de ce pays et le montant dans sa devise. */
    private void appliquerPays() {
        operateur = "";
        paysBouton.setText(pays.flag() + "  " + pays.name + "  (+" + pays.dial + ")  ▾");
        indicatif.setText("Indicatif ajouté automatiquement : +" + pays.dial);
        montantVue.setText(prix + " FCFA");
        operateursBox.removeAllViews();
        TextView attente = AuthUi.note(this, "Chargement des réseaux…");
        operateursBox.addView(attente);
        final int jeton = ++jetonOperateurs;
        try {
            Paiement.appeler(this, new JSONObject().put("action", "operators").put("country", pays.iso),
                    new Paiement.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    if (ferme || jeton != jetonOperateurs) return;
                    afficherOperateurs(data);
                }

                @Override
                public void onError(String message) {
                    if (ferme || jeton != jetonOperateurs) return;
                    operateursBox.removeAllViews();
                    operateursBox.addView(AuthUi.note(PaymentActivity.this, message));
                    operateursBox.addView(AuthUi.link(PaymentActivity.this, "Réessayer", v -> appliquerPays()));
                }
            });
        } catch (Exception e) {
            attente.setText("Impossible de charger les réseaux.");
        }
    }

    private void afficherOperateurs(JSONObject data) {
        operateursBox.removeAllViews();
        JSONArray ops = data.optJSONArray("operators");
        if (ops == null || ops.length() == 0) {
            operateursBox.addView(AuthUi.note(this, "Le paiement Mobile Money n'est pas encore disponible pour ce pays. Choisissez un autre pays."));
            return;
        }
        if (data.has("amount")) {
            long montant = data.optLong("amount", prix);
            String devise = data.optString("currency", "XOF");
            montantVue.setText("XOF".equals(devise) ? prix + " FCFA" : montant + " " + devise + "  (≈ " + prix + " FCFA)");
        }
        LinearLayout ligne = null;
        final java.util.List<TextView> boutons = new java.util.ArrayList<>();
        final java.util.List<String> slugs = new java.util.ArrayList<>();
        for (int i = 0; i < ops.length(); i++) {
            JSONObject o = ops.optJSONObject(i);
            if (o == null) continue;
            if (ligne == null || ligne.getChildCount() == 2) {
                ligne = ligneChoix();
                operateursBox.addView(ligne);
            }
            final String slug = o.optString("slug");
            final int index = slugs.size();
            slugs.add(slug);
            TextView b = choix(o.optString("name", slug), () -> {
                operateur = slug;
                for (int k = 0; k < boutons.size(); k++) marquer(boutons.get(k), k == index);
            });
            marquer(b, false);
            boutons.add(b);
            ligne.addView(b);
        }
        if (slugs.size() == 1) { operateur = slugs.get(0); marquer(boutons.get(0), true); }
    }

    private LinearLayout ligneChoix() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        l.setLayoutParams(lp);
        return l;
    }

    private TextView choix(String texte, Runnable action) {
        TextView t = Ui.text(this, texte, 14, Ui.TEXTE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private void marquer(TextView t, boolean actif) {
        t.setBackground(Ui.forme(this, actif ? Ui.JAUNE_CLAIR : Color.WHITE, actif ? Ui.VERT_FONCE : Ui.BORDURE, 12));
    }

    private void lancer() {
        String tel = numero.getText().toString().trim();
        if (operateur.isEmpty()) { Toast.makeText(this, "Choisissez votre réseau Mobile Money.", Toast.LENGTH_LONG).show(); return; }
        if (tel.replaceAll("\\D", "").length() < 8) { numero.setError("Saisissez votre numéro."); numero.requestFocus(); return; }
        occupe(true, "Envoi de la demande de paiement…");
        try {
            JSONObject body = new JSONObject().put("action", "collect").put("country", pays.iso)
                    .put("operator", operateur).put("phone", tel).put("receiver", recepteur);
            Paiement.appeler(this, body, new Paiement.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    if (ferme) return;
                    if (data.optBoolean("paid", false)) { acces(); return; }
                    String status = data.optString("status", "pending");
                    if ("rejected".equals(status)) { occupe(false, "Paiement refusé. Vérifiez votre numéro et réessayez."); return; }
                    reference = data.optString("reference", "");
                    String lien = data.optString("provider_link", "");
                    if (!lien.isEmpty() && !"null".equals(lien)) Ui.ouvrir(PaymentActivity.this, lien);
                    essais = 0;
                    occupe(true, "Confirmez le paiement sur votre téléphone…");
                    handler.postDelayed(PaymentActivity.this::verifier, INTERVALLE_MS);
                }

                @Override
                public void onError(String message) {
                    if (!ferme) occupe(false, message);
                }
            });
        } catch (Exception e) {
            occupe(false, "Impossible de préparer le paiement.");
        }
    }

    private void verifier() {
        if (ferme || reference == null || reference.isEmpty()) return;
        essais++;
        try {
            Paiement.appeler(this, new JSONObject().put("action", "check").put("reference", reference), new Paiement.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    if (ferme) return;
                    String status = data.optString("status", "pending");
                    if (data.optBoolean("paid", false)) { acces(); return; }
                    if ("rejected".equals(status)) { occupe(false, "Paiement refusé ou annulé. Vous pouvez réessayer."); return; }
                    suite();
                }

                @Override
                public void onError(String message) {
                    if (!ferme) suite(); // coupure réseau passagère : on continue
                }
            });
        } catch (Exception e) {
            suite();
        }
    }

    private void suite() {
        if (essais >= ESSAIS_MAX) {
            occupe(false, "Pas de confirmation reçue. Si vous avez payé, touchez « J'ai déjà payé · Vérifier mon accès ».");
            return;
        }
        handler.postDelayed(this::verifier, INTERVALLE_MS);
    }

    private void occupe(boolean occupe, String message) {
        Ui.occupe(payer, payerBar, occupe, "Payer", "Paiement en cours…");
        if (numero != null) numero.setEnabled(!occupe);
        if (etat != null) etat.setText(message);
    }

    private void acces() { acces(false); }

    private void acces(boolean admin) {
        Paiement.memoriser(this, true);
        Paiement.memoriserAdmin(this, admin);
        Toast.makeText(this, admin ? "Accès administrateur." : "Paiement confirmé. Bon apprentissage !", Toast.LENGTH_LONG).show();
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private void deconnecter() {
        AuthStore.logout(this);
        startActivity(new Intent(this, AuthActivity.class));
        finish();
    }
}
