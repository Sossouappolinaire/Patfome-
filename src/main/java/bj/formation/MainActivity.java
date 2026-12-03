package bj.formation;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;

/** Accueil à 4 onglets : Accueil, Révision, Communauté, Profil. */
public class MainActivity extends Activity {

    static final String WA1 = "https://wa.me/2290195501564";
    static final String WA2 = "https://wa.me/2290167924076";

    private static final String[] NAV_ICONES = {"🏠", "🔁", "👥", "👤"};
    private static final String[] NAV_TITRES = {"Accueil", "Révision", "Communauté", "Profil"};

    private FrameLayout contenu;
    private final LinearLayout[] navItems = new LinearLayout[4];
    private ScrollView scrollCourant;
    private int onglet = 0;
    private int dernierOnglet = -1;
    private final int[] scrollY = new int[4];

    private boolean revVocab = false;
    private int deckOuvert = -1;
    private final Set<String> ouverts = new HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AuthStore.isConnected(this)) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        if (!Paiement.estPaye(this)) {
            startActivity(new Intent(this, PaymentActivity.class));
            finish();
            return;
        }
        Modules.toucherSerie(this);
        ProfilSync.sync(this);
        rafraichirAcces();

        LinearLayout ecran = new LinearLayout(this);
        ecran.setOrientation(LinearLayout.VERTICAL);
        ecran.setBackgroundColor(Ui.FOND);

        contenu = new FrameLayout(this);
        contenu.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        ecran.addView(contenu);
        ecran.addView(creerNav());
        setContentView(ecran);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!AuthStore.isConnected(this)) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        if (!Paiement.estPaye(this)) {
            startActivity(new Intent(this, PaymentActivity.class));
            finish();
            return;
        }
        afficher(onglet);
    }

    /** Revérifie auprès du serveur le rôle admin / l'accès payé (le panneau admin apparaît même si la copie locale est ancienne). */
    private void rafraichirAcces() {
        try {
            Paiement.appeler(this, new org.json.JSONObject().put("action", "status"), new Paiement.Callback() {
                @Override
                public void onSuccess(org.json.JSONObject d) {
                    boolean admin = d.optBoolean("admin", false);
                    boolean avant = Paiement.estAdmin(MainActivity.this);
                    Paiement.memoriserAdmin(MainActivity.this, admin);
                    if (d.optBoolean("paid", false)) Paiement.memoriser(MainActivity.this, true);
                    if (admin != avant && !isFinishing() && contenu != null) afficher(onglet);
                }

                @Override
                public void onError(String message) { /* hors ligne : on garde la copie locale */ }
            });
        } catch (Exception ignored) { }
    }

    // ───────────────────────── Navigation du bas ─────────────────────────

    private LinearLayout creerNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Color.WHITE);
        nav.setElevation(Ui.dp(this, 8));
        int p = Ui.dp(this, 8);
        nav.setPadding(p, Ui.dp(this, 6), p, Ui.dp(this, 6));

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            it.setLayoutParams(lp);

            TextView ic = Ui.text(this, NAV_ICONES[i], 20, Ui.TEXTE, false);
            ic.setGravity(Gravity.CENTER);
            TextView ti = Ui.text(this, NAV_TITRES[i], 11, Ui.TEXTE, true);
            ti.setGravity(Gravity.CENTER);
            it.addView(ic);
            it.addView(ti);
            it.setOnClickListener(v -> afficher(idx));
            navItems[i] = it;
            nav.addView(it);
        }
        return nav;
    }

    private void majNav() {
        for (int i = 0; i < 4; i++) {
            Ui.fond(navItems[i], i == onglet ? Ui.JAUNE : Color.TRANSPARENT, 0);
        }
    }

    private void afficher(int t) {
        if (scrollCourant != null && dernierOnglet >= 0) {
            scrollY[dernierOnglet] = scrollCourant.getScrollY();
        }
        onglet = t;
        dernierOnglet = t;
        contenu.removeAllViews();

        final ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        root.setPadding(p, Ui.dp(this, 28), p, p);
        sv.addView(root);

        switch (t) {
            case 0: accueil(root); break;
            case 1: revision(root); break;
            case 2: communaute(root); break;
            default: profil(root); break;
        }

        contenu.addView(sv);
        scrollCourant = sv;
        final int y = scrollY[t];
        sv.post(() -> sv.scrollTo(0, y));
        majNav();
    }

    // ───────────────────────── Onglet Accueil ─────────────────────────

    private void accueil(LinearLayout root) {
        int n = Modules.TITRES.length;

        // Barre du haut : avatar, série, étoiles
        LinearLayout haut = new LinearLayout(this);
        haut.setOrientation(LinearLayout.HORIZONTAL);
        haut.setGravity(Gravity.CENTER_VERTICAL);
        haut.addView(Ui.pastille(this, "🎓", 44, Ui.JAUNE, 0));
        View espace = new View(this);
        espace.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        haut.addView(espace);
        haut.addView(Ui.chip(this, "🔥 " + Modules.serie(this), Color.WHITE, Ui.TEXTE));
        haut.addView(Ui.chip(this, "⭐ " + Modules.nbFinis(this) + "/" + n, Color.WHITE, Ui.TEXTE));
        root.addView(haut, marge(0, 14));

        // Carte « Ma progression »
        int finis = Modules.nbFinis(this);
        String niveau = Modules.bonusValide(this) ? "Développeur mobile et web 🌐"
                : Modules.examenReussi(this) ? "Développeur certifié 🎓"
                : finis == n ? "Développeur d'applications"
                : finis >= 3 ? "Intermédiaire" : "Débutant";
        LinearLayout prog = Ui.card(this, Color.WHITE);
        prog.addView(Ui.text(this, "Voir ma progression", 12, Ui.GRIS, false));
        LinearLayout ligne = new LinearLayout(this);
        ligne.setOrientation(LinearLayout.HORIZONTAL);
        ligne.setGravity(Gravity.CENTER_VERTICAL);
        TextView nv = Ui.text(this, niveau, 20, Ui.TEXTE, true);
        nv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ligne.addView(nv);
        ligne.addView(Ui.text(this, "➜", 20, Ui.TEXTE, true));
        prog.addView(ligne);
        prog.addView(Ui.barre(this, Modules.pourcentGlobal(this), Ui.VERT, Ui.BORDURE));
        prog.setOnClickListener(v -> afficher(3));
        root.addView(prog);

        // Titre du parcours
        TextView parcours = Ui.text(this, "Parcours : Développeur d'Applications Mobiles",
                16, Ui.TEXTE, true);
        parcours.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 10));
        root.addView(parcours);

        for (int m = 0; m < n; m++) carteUnite(root, m);

        TextView apres = Ui.text(this, "Après les 15 jours : examen et bonus", 16, Ui.TEXTE, true);
        apres.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 10));
        root.addView(apres);
        carteUnite(root, Modules.EXAMEN);
        carteUnite(root, Modules.BONUS);

        // Infos pratiques
        LinearLayout infos = Ui.card(this, Color.WHITE);
        infos.addView(Ui.text(this, "🗓 Durée : 15 jours", 16, Ui.TEXTE, true));
        TextView h = Ui.text(this,
                "⏰ Lundi, mardi, mercredi, jeudi et vendredi\nde 18h à 21h, heure du Bénin",
                15, Ui.TEXTE, false);
        h.setPadding(0, Ui.dp(this, 6), 0, 0);
        infos.addView(h);
        TextView fin = Ui.text(this,
                "📝 Une évaluation chaque soir\n🎓 Un examen final à la fin\n🌐 Bonus : créer un site web et le publier sur GitHub",
                15, Ui.TEXTE, false);
        fin.setPadding(0, Ui.dp(this, 8), 0, 0);
        infos.addView(fin);
        root.addView(infos);

        // Offre
        LinearLayout offre = Ui.card(this, Ui.ORANGE);
        offre.addView(Ui.text(this, "🎉 OFFRE SPÉCIALE FÊTES", 15, Color.WHITE, true));
        offre.addView(Ui.text(this, "10 000 FCFA seulement", 26, Color.WHITE, true));
        offre.addView(Ui.text(this, "Prix cadeau • ⚠️ Places limitées", 14, Color.WHITE, false));
        root.addView(offre);

        // Inscription
        TextView ins = Ui.text(this, "📞 Inscriptions et renseignements", 18, Ui.TEXTE, true);
        ins.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        root.addView(ins);
        root.addView(Ui.button(this, "WhatsApp : +229 01 95 50 15 64", Ui.VERT,
                v -> Ui.ouvrir(this, WA1)));
        root.addView(Ui.button(this, "WhatsApp : +229 01 67 92 40 76", Ui.VERT,
                v -> Ui.ouvrir(this, WA2)));
    }

    private void carteUnite(LinearLayout root, final int m) {
        int bg = Ui.UNITES[m % Ui.UNITES.length];
        int fg = Ui.texteSur(bg);
        int total = Modules.nbSections(m);
        int faits = Modules.sectionsFaites(this, m);
        boolean fini = Modules.estFini(this, m);
        boolean verrou = !Modules.debloque(this, m);

        LinearLayout carte = Ui.card(this, bg);
        LinearLayout rangee = new LinearLayout(this);
        rangee.setOrientation(LinearLayout.HORIZONTAL);
        rangee.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        String etiquette = m == Modules.EXAMEN ? "Examen final" : m == Modules.BONUS ? "🎁 Bonus" : "Jour " + (m + 1);
        col.addView(Ui.text(this, (fini ? "✅ " : verrou ? "🔒 " : "") + etiquette, 12, fg, true));
        TextView titre = Ui.text(this, Modules.titre(m), 18, fg, true);
        titre.setPadding(0, Ui.dp(this, 4), 0, 0);
        col.addView(titre);

        String[] lignes = Modules.details(m).split("\n");
        String desc = lignes[0].replace("• ", "");
        if (lignes.length > 1) desc += " · " + lignes[1].replace("• ", "");
        TextView d = Ui.text(this, desc, 13, fg, false);
        d.setPadding(0, Ui.dp(this, 6), 0, 0);
        col.addView(d);

        if (total > 0) {
            col.addView(Ui.text(this, "Sections " + faits + "/" + total, 12, fg, true));
            col.addView(Ui.points(this, faits, total, fg, Ui.alpha(fg, 80)));
        }
        if (Modules.note(this, m) >= 0) {
            col.addView(Ui.text(this, "📝 Note : " + Modules.note(this, m) + "/20", 12, fg, true));
        }
        String libelle;
        if (verrou) libelle = "🔒 Verrouillé";
        else if (m == Modules.EXAMEN) libelle = fini ? "Refaire l'examen" : Modules.note(this, m) >= 0 ? "Repasser l'examen" : "Passer l'examen";
        else libelle = fini ? "Revoir" : faits > 0 ? "Continuer" : "Commencer";
        col.addView(Ui.pill(this, libelle, Color.WHITE, Ui.TEXTE, v -> ouvrirModule(m)));

        rangee.addView(col);
        rangee.addView(Ui.pastille(this, Modules.icone(m), 76, Ui.alpha(Color.WHITE, 90), 12));
        carte.addView(rangee);
        carte.setOnClickListener(v -> ouvrirModule(m));
        root.addView(carte);
    }

    private void ouvrirModule(int m) {
        if (!Modules.debloque(this, m)) {
            String msg = m == Modules.BONUS
                    ? "🔒 Réussissez d'abord l'examen final (" + Modules.seuil(Modules.EXAMEN) + "/20 minimum)."
                    : "🔒 Réussissez d'abord l'évaluation du jour " + m + " (" + Modules.MOYENNE + "/20 minimum).";
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        // L'examen final est une évaluation sans cours : on ouvre directement les questions
        Intent it = new Intent(this, m == Modules.EXAMEN ? EvaluationActivity.class : ModuleActivity.class);
        it.putExtra("index", m);
        startActivity(it);
    }

    // ───────────────────────── Onglet Révision ─────────────────────────

    private void revision(LinearLayout root) {
        root.addView(titre("Révision"), marge(0, 12));

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        int q = Ui.dp(this, 4);
        seg.setPadding(q, q, q, q);
        seg.setBackground(Ui.forme(this, Color.parseColor("#F1EAD3"), 0, 22));
        seg.addView(segment("Jours", false));
        seg.addView(segment("Vocabulaire", true));
        root.addView(seg, marge(0, 16));

        if (!revVocab) {
            for (int m = 0; m < Modules.TITRES.length; m++) {
                final int idx = m;
                int total = Modules.nbSections(m);
                int faits = Modules.sectionsFaites(this, m);
                LinearLayout c = Ui.card(this, Color.WHITE);
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.addView(Ui.pastille(this, Modules.ICONES[m], 48, Ui.JAUNE_CLAIR, 0));
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(Ui.dp(this, 12), 0, 0, 0);
                col.setLayoutParams(lp);
                col.addView(Ui.text(this, (Modules.debloque(this, m) ? "" : "🔒 ") + "Jour " + (m + 1) + " · " + Modules.TITRES[m],
                        15, Ui.TEXTE, true));
                col.addView(Ui.text(this, faits + "/" + total + " sections"
                        + (Modules.estFini(this, m) ? " · terminé" : ""), 12, Ui.GRIS, false));
                r.addView(col);
                c.addView(r);
                c.addView(Ui.barre(this, total == 0 ? 0 : faits * 100 / total, Ui.VERT, Ui.BORDURE));
                c.setOnClickListener(v -> ouvrirModule(idx));
                root.addView(c);
            }
            return;
        }

        // Mot du jour
        int[] md = Glossaire.motDuJour(Modules.jour());
        root.addView(sousTitre("Mot du jour"));
        LinearLayout mot = Ui.card(this, Color.WHITE);
        LinearLayout etiquette = new LinearLayout(this);
        etiquette.setOrientation(LinearLayout.HORIZONTAL);
        TextView chip = Ui.chip(this, "Jour " + (md[0] + 1), Ui.JAUNE_CLAIR, Ui.TEXTE);
        ((LinearLayout.LayoutParams) chip.getLayoutParams()).setMargins(0, 0, 0, 0);
        etiquette.addView(chip);
        mot.addView(etiquette);
        TextView terme = Ui.text(this, Glossaire.TERMES[md[0]][md[1]][0], 22, Ui.TEXTE, true);
        terme.setPadding(0, Ui.dp(this, 10), 0, 0);
        mot.addView(terme);
        TextView def = Ui.text(this, Glossaire.TERMES[md[0]][md[1]][1], 14, Ui.GRIS, false);
        def.setPadding(0, Ui.dp(this, 4), 0, 0);
        mot.addView(def);
        root.addView(mot);

        // Paquets
        root.addView(sousTitre("Mes paquets (touchez un paquet)"));
        for (int m = 0; m < Modules.TITRES.length; m++) {
            final int idx = m;
            int total = Modules.nbTermes(m);
            int appris = Modules.nbTermesAppris(this, m);
            LinearLayout c = Ui.card(this, Color.WHITE);
            TextView t = Ui.text(this, "Paquet " + (m + 1) + " · " + Modules.TITRES[m], 15, Ui.TEXTE, true);
            c.addView(t);
            c.addView(Ui.text(this, appris + "/" + total + " appris", 12, Ui.GRIS, false));
            c.addView(Ui.barre(this, total == 0 ? 0 : appris * 100 / total, Ui.ORANGE, Ui.BORDURE));
            c.setOnClickListener(v -> {
                deckOuvert = (deckOuvert == idx) ? -1 : idx;
                afficher(1);
            });
            root.addView(c);
            if (deckOuvert == m) {
                for (int k = 0; k < total; k++) ligneTerme(root, m, k);
            }
        }
    }

    private void ligneTerme(LinearLayout root, final int m, final int k) {
        final String cle = m + "_" + k;
        final boolean appris = Modules.termeAppris(this, m, k);
        boolean ouvert = ouverts.contains(cle);

        LinearLayout c = Ui.card(this, appris ? Ui.JAUNE_CLAIR : Color.WHITE);
        ((LinearLayout.LayoutParams) c.getLayoutParams()).setMargins(Ui.dp(this, 14), 0, 0, Ui.dp(this, 8));
        TextView t = Ui.text(this, (appris ? "✓ " : "") + Glossaire.TERMES[m][k][0], 15, Ui.TEXTE, true);
        c.addView(t);
        if (ouvert) {
            TextView d = Ui.text(this, Glossaire.TERMES[m][k][1], 14, Ui.TEXTE, false);
            d.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(d);
            c.addView(Ui.pill(this, appris ? "Pas encore" : "J'ai appris ✓",
                    appris ? Ui.BORDURE : Ui.VERT, appris ? Ui.TEXTE : Color.WHITE, v -> {
                        Modules.marquerTerme(this, m, k, !appris);
                        afficher(1);
                    }));
        }
        c.setOnClickListener(v -> {
            if (!ouverts.remove(cle)) ouverts.add(cle);
            afficher(1);
        });
        root.addView(c);
    }

    private TextView segment(String label, final boolean versVocab) {
        boolean actif = (revVocab == versVocab);
        TextView t = Ui.text(this, label, 14, Ui.TEXTE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (actif) t.setBackground(Ui.forme(this, Color.WHITE, Ui.BORDURE, 20));
        t.setOnClickListener(v -> {
            revVocab = versVocab;
            afficher(1);
        });
        return t;
    }

    // ───────────────────────── Onglet Communauté ─────────────────────────

    private void communaute(LinearLayout root) {
        root.addView(titre("Communauté"), marge(0, 12));

        LinearLayout c = Ui.card(this, Ui.JAUNE);
        c.addView(Ui.text(this, "👥 Rejoignez la formation", 18, Ui.TEXTE, true));
        TextView t = Ui.text(this,
                "Inscrivez-vous, posez vos questions et échangez avec les autres apprenants sur WhatsApp.",
                14, Ui.TEXTE, false);
        t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        c.addView(t);
        c.addView(Ui.button(this, "WhatsApp : +229 01 95 50 15 64", Ui.VERT_FONCE,
                v -> Ui.ouvrir(this, WA1)));
        c.addView(Ui.button(this, "WhatsApp : +229 01 67 92 40 76", Ui.VERT_FONCE,
                v -> Ui.ouvrir(this, WA2)));
        root.addView(c);

        LinearLayout conseil = Ui.card(this, Color.WHITE);
        conseil.addView(Ui.text(this, "💡 Conseil du formateur", 16, Ui.TEXTE, true));
        TextView ct = Ui.text(this,
                "Quand Claude vous donne du code, demandez-lui de l'expliquer ligne par ligne. "
                        + "Et quand une compilation échoue, copiez les dernières lignes de l'erreur "
                        + "et envoyez-les-lui : il corrige en quelques secondes.",
                14, Ui.TEXTE, false);
        ct.setLineSpacing(0, 1.3f);
        ct.setPadding(0, Ui.dp(this, 6), 0, 0);
        conseil.addView(ct);
        root.addView(conseil);
    }

    // ───────────────────────── Onglet Profil ─────────────────────────

    private void profil(LinearLayout root) {
        int n = Modules.TITRES.length;
        root.addView(titre("Profil"), marge(0, 12));

        LinearLayout haut = new LinearLayout(this);
        haut.setOrientation(LinearLayout.HORIZONTAL);
        haut.setGravity(Gravity.CENTER_VERTICAL);
        String photo = AuthStore.photo(this);
        if (!photo.isEmpty()) {
            ImageView avatar = new ImageView(this);
            avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.setBackground(Ui.forme(this, Ui.JAUNE, Ui.BORDURE, 36));
            avatar.setClipToOutline(true);
            try {
                avatar.setImageURI(Uri.parse(photo));
            } catch (Exception ignored) {
                avatar.setImageResource(android.R.drawable.ic_menu_myplaces);
            }
            LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72));
            avatar.setLayoutParams(avatarLp);
            haut.addView(avatar);
        } else {
            haut.addView(Ui.pastille(this, "🎓", 72, Ui.JAUNE, 0));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 14), 0, 0, 0);
        col.setLayoutParams(lp);
        String prenom = AuthStore.prenom(this);
        String nom = AuthStore.nom(this);
        col.addView(Ui.text(this, (prenom + " " + nom).trim(), 20, Ui.TEXTE, true));
        col.addView(Ui.text(this, AuthStore.email(this), 13, Ui.GRIS, false));
        col.addView(Ui.text(this, AuthStore.course(this), 13, Ui.VERT_FONCE, true));
        haut.addView(col);
        root.addView(haut, marge(0, 16));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.addView(stat("🔥", String.valueOf(Modules.serie(this)), "jours d'affilée"));
        stats.addView(stat("✅", Modules.nbFinis(this) + "/" + n, "jours réussis"));
        stats.addView(stat("📚", String.valueOf(Modules.totalAppris(this)), "mots appris"));
        root.addView(stats, marge(0, 4));

        LinearLayout fin = Ui.card(this, Color.WHITE);
        int ne = Modules.note(this, Modules.EXAMEN);
        int nb = Modules.note(this, Modules.BONUS);
        fin.addView(Ui.text(this, "🎓 Examen final : "
                + (ne < 0 ? "pas encore passé" : ne + "/20" + (Modules.examenReussi(this) ? " · réussi" : " · à repasser")),
                15, Ui.TEXTE, true));
        TextView bl = Ui.text(this, "🌐 Bonus site web : "
                + (!Modules.debloque(this, Modules.BONUS) ? "débloqué après l'examen"
                : Modules.bonusValide(this) ? "validé (" + nb + "/20)" : "cours disponible"),
                15, Ui.TEXTE, false);
        bl.setPadding(0, Ui.dp(this, 6), 0, 0);
        fin.addView(bl);
        root.addView(fin);

        LinearLayout prog = Ui.card(this, Color.WHITE);
        prog.addView(Ui.text(this, "Progression du cours : " + Modules.pourcentGlobal(this) + " %",
                16, Ui.TEXTE, true));
        prog.addView(Ui.barre(this, Modules.pourcentGlobal(this), Ui.VERT, Ui.BORDURE));
        root.addView(prog);

        root.addView(Ui.button(this, "Réinitialiser ma progression", Color.parseColor("#B3402F"), v ->
                new AlertDialog.Builder(this)
                        .setTitle("Réinitialiser ?")
                        .setMessage("Votre progression, vos notes, votre série et vos mots appris seront effacés.")
                        .setPositiveButton("Effacer", (dlg, w) -> {
                            Modules.reinitialiser(this);
                            Modules.toucherSerie(this);
                            afficher(3);
                        })
                        .setNegativeButton("Annuler", null)
                        .show()));

        if (Paiement.estAdmin(this)) {
            root.addView(Ui.button(this, "👑 Espace administrateur", Ui.ORANGE,
                    v -> startActivity(new Intent(this, AdminActivity.class))));
        }

        root.addView(Ui.button(this, "Se déconnecter", Ui.VERT_FONCE, v -> {
            AuthStore.logout(this);
            startActivity(new Intent(this, AuthActivity.class));
            finish();
        }));
    }

    private LinearLayout stat(String emoji, String nombre, String label) {
        LinearLayout c = Ui.card(this, Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), Ui.dp(this, 12));
        c.setLayoutParams(lp);
        TextView e = Ui.text(this, emoji, 22, Ui.TEXTE, false);
        e.setGravity(Gravity.CENTER);
        TextView nb = Ui.text(this, nombre, 20, Ui.TEXTE, true);
        nb.setGravity(Gravity.CENTER);
        TextView lb = Ui.text(this, label, 11, Ui.GRIS, false);
        lb.setGravity(Gravity.CENTER);
        c.addView(e);
        c.addView(nb);
        c.addView(lb);
        return c;
    }

    // ───────────────────────── Petits outils ─────────────────────────

    private TextView titre(String s) {
        return Ui.text(this, s, 26, Ui.TEXTE, true);
    }

    private TextView sousTitre(String s) {
        TextView t = Ui.text(this, s, 16, Ui.TEXTE, true);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, Ui.dp(this, 8));
        return t;
    }

    private LinearLayout.LayoutParams marge(int haut, int bas) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, haut), 0, Ui.dp(this, bas));
        return lp;
    }
}
