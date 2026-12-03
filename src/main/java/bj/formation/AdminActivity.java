package bj.formation;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/** Espace administrateur : élèves inscrits, qui a payé, qui est inscrit sans payer. */
public class AdminActivity extends Activity {

    private LinearLayout root;
    private LinearLayout resume;
    private LinearLayout liste;
    private TextView etat;
    private EditText recherche;
    private final TextView[] filtres = new TextView[3];
    private JSONArray eleves = new JSONArray();
    private String filtre = "tous";
    private boolean ferme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AuthStore.isConnected(this)) { finish(); return; }
        ScrollView scroll = AuthUi.page(this);
        root = AuthUi.column(this, 18);
        scroll.addView(root);
        setContentView(scroll);
        getWindow().setStatusBarColor(Ui.FOND);
        getWindow().setNavigationBarColor(Ui.FOND);
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        root.addView(AuthUi.heading(this, "👑 Espace administrateur", 22));
        resume = new LinearLayout(this);
        resume.setOrientation(LinearLayout.VERTICAL);
        root.addView(resume);

        LinearLayout ligne = new LinearLayout(this);
        ligne.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpl.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        ligne.setLayoutParams(lpl);
        final String[] ids = {"tous", "payes", "sans"};
        final String[] noms = {"Tous", "Payés", "Sans paiement"};
        for (int i = 0; i < 3; i++) {
            final String id = ids[i];
            TextView t = Ui.text(this, noms[i], 13, Ui.TEXTE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> { filtre = id; afficher(); });
            filtres[i] = t;
            ligne.addView(t);
        }
        root.addView(ligne);

        recherche = AuthUi.input(this, "Rechercher (e-mail ou nom)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        recherche.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { afficher(); }
        });
        root.addView(recherche);

        etat = AuthUi.note(this, "Chargement…");
        etat.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        root.addView(etat);
        liste = new LinearLayout(this);
        liste.setOrientation(LinearLayout.VERTICAL);
        root.addView(liste);

        root.addView(Ui.button(this, "Actualiser", Ui.VERT_FONCE, v -> charger()));
        root.addView(AuthUi.link(this, "← Retour", v -> finish()));
        charger();
    }

    @Override
    protected void onDestroy() {
        ferme = true;
        super.onDestroy();
    }

    private void charger() {
        etat.setText("Chargement…");
        try {
            Paiement.appeler(this, new JSONObject().put("action", "admin_list"), new Paiement.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    if (ferme) return;
                    eleves = data.optJSONArray("eleves") == null ? new JSONArray() : data.optJSONArray("eleves");
                    resume(data);
                    afficher();
                }

                @Override
                public void onError(String message) {
                    if (ferme) return;
                    etat.setText(message);
                }
            });
        } catch (Exception e) {
            etat.setText("Impossible de contacter le serveur.");
        }
    }

    private void valider(String userId) {
        etat.setText("Validation en cours…");
        try {
            Paiement.appeler(this, new JSONObject().put("action", "admin_validate").put("user_id", userId), new Paiement.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    if (ferme) return;
                    Toast.makeText(AdminActivity.this, "Accès validé.", Toast.LENGTH_LONG).show();
                    charger();
                }

                @Override
                public void onError(String message) {
                    if (ferme) return;
                    etat.setText(message);
                }
            });
        } catch (Exception ex) {
            etat.setText("Impossible de contacter le serveur.");
        }
    }

    private void resume(JSONObject d) {
        resume.removeAllViews();
        LinearLayout l1 = new LinearLayout(this);
        l1.setOrientation(LinearLayout.HORIZONTAL);
        l1.addView(carte("👥", String.valueOf(d.optInt("total")), "Inscrits"));
        l1.addView(carte("✅", String.valueOf(d.optInt("payes")), "Ont payé"));
        l1.addView(carte("⏳", String.valueOf(d.optInt("sans_paiement")), "Sans paiement"));
        resume.addView(l1);
        TextView rev = Ui.text(this, "Total encaissé : " + d.optLong("revenus_xof") + " FCFA", 15, Ui.VERT_FONCE, true);
        rev.setGravity(Gravity.CENTER);
        rev.setPadding(0, Ui.dp(this, 10), 0, 0);
        resume.addView(rev);
    }

    private LinearLayout carte(String emoji, String nombre, String label) {
        LinearLayout c = Ui.card(this, Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
        c.setLayoutParams(lp);
        c.setGravity(Gravity.CENTER);
        c.addView(Ui.text(this, emoji + " " + nombre, 20, Ui.TEXTE, true));
        c.addView(Ui.text(this, label, 11, Ui.GRIS, false));
        return c;
    }

    private void afficher() {
        String[] ids = {"tous", "payes", "sans"};
        for (int i = 0; i < 3; i++) {
            boolean actif = ids[i].equals(filtre);
            filtres[i].setBackground(Ui.forme(this, actif ? Ui.JAUNE_CLAIR : Color.WHITE, actif ? Ui.VERT_FONCE : Ui.BORDURE, 12));
        }
        liste.removeAllViews();
        String q = recherche.getText().toString().trim().toLowerCase(Locale.ROOT);
        int n = 0;
        for (int i = 0; i < eleves.length(); i++) {
            JSONObject e = eleves.optJSONObject(i);
            if (e == null) continue;
            String statut = e.optString("statut");
            boolean paye = "paye".equals(statut);
            boolean admin = "admin".equals(statut);
            if ("payes".equals(filtre) && !paye) continue;
            if ("sans".equals(filtre) && (paye || admin)) continue;
            String email = e.optString("email");
            String nom = e.optString("nom");
            if (!q.isEmpty() && !(email + " " + nom).toLowerCase(Locale.ROOT).contains(q)) continue;
            liste.addView(ligne(e));
            n++;
        }
        etat.setText(n == 0 ? "Aucun élève dans cette liste." : n + " élève(s) affiché(s)");
    }

    private View ligne(JSONObject e) {
        LinearLayout c = Ui.card(this, Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        c.setLayoutParams(lp);

        String nom = e.optString("nom");
        c.addView(Ui.text(this, nom.isEmpty() ? e.optString("email") : nom, 15, Ui.TEXTE, true));
        if (!nom.isEmpty()) c.addView(Ui.text(this, e.optString("email"), 13, Ui.GRIS, false));

        String statut = e.optString("statut");
        String libelle;
        int bg;
        int fg = Color.WHITE;
        switch (statut) {
            case "admin": libelle = "👑 Administrateur"; bg = Ui.BLEU_FONCE; break;
            case "paye": libelle = "✅ Payé"; bg = Ui.VERT; break;
            case "en_attente": libelle = "⏳ Paiement en cours"; bg = Ui.JAUNE; fg = Ui.TEXTE; break;
            case "refuse": libelle = "❌ Paiement refusé"; bg = Ui.ORANGE; break;
            default: libelle = "Inscrit sans payer"; bg = Ui.ORANGE; break;
        }
        TextView chip = Ui.chip(this, libelle, bg, fg);
        ((LinearLayout.LayoutParams) chip.getLayoutParams()).setMargins(0, Ui.dp(this, 8), 0, 0);
        c.addView(chip);

        StringBuilder sb = new StringBuilder("Inscrit le " + date(e.optString("inscrit_le")));
        String derniere = e.optString("derniere_connexion", "");
        if (!derniere.isEmpty() && !"null".equals(derniere)) sb.append("\nDernière connexion : ").append(date(derniere));
        if ("paye".equals(statut)) {
            sb.append("\nPayé le ").append(date(e.optString("paye_le")));
            if (!e.isNull("montant")) sb.append(" · ").append(e.optLong("montant")).append(" FCFA");
            if (!e.isNull("montant_paye") && !"XOF".equals(e.optString("devise_payee"))) {
                sb.append(" (").append(e.optLong("montant_paye")).append(" ").append(e.optString("devise_payee")).append(")");
            }
            String pays = e.optString("pays", "");
            String reseau = e.optString("reseau", "");
            if (!"null".equals(pays) && !pays.isEmpty()) sb.append("\n").append(pays);
            if (!"null".equals(reseau) && !reseau.isEmpty()) sb.append(" · ").append(reseau);
            String vers = e.optString("versement", "");
            if (!vers.isEmpty() && !"null".equals(vers)) {
                sb.append(e.optBoolean("versement_probleme") ? "\n⚠ Versement à vérifier : " : "\nVersement : ").append(vers);
            }
            if (e.optBoolean("valide_admin")) sb.append("\nAccès validé par l'administrateur");
        } else if (!"admin".equals(statut) && e.optInt("tentatives") > 0) {
            sb.append("\nTentatives de paiement : ").append(e.optInt("tentatives"));
        }
        TextView det = Ui.text(this, sb.toString(), 12, Ui.GRIS, false);
        det.setLineSpacing(0, 1.2f);
        det.setPadding(0, Ui.dp(this, 8), 0, 0);
        c.addView(det);

        if (!"paye".equals(statut) && !"admin".equals(statut)) {
            final String id = e.optString("user_id");
            final String qui = e.optString("email");
            c.addView(Ui.pill(this, "✔ Valider l'accès aux cours", Ui.VERT_FONCE, Color.WHITE, v ->
                    new AlertDialog.Builder(this)
                            .setTitle("Valider l'accès ?")
                            .setMessage(qui + " aura accès à tous les cours sans payer (paiement vérifié ou accordé par vous).")
                            .setPositiveButton("Valider", (d, w) -> valider(id))
                            .setNegativeButton("Annuler", null)
                            .show()));
        }
        return c;
    }

    /** 2026-12-03T08:20:11Z -> 03/12/2026 */
    private static String date(String iso) {
        if (iso == null || iso.length() < 10 || "null".equals(iso)) return "—";
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }
}
