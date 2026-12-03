> **Base de données : Patfome utilise la même base que Ps-main** (`nswbnehddpjankmcymsg`). Lancez `supabase/ps-main-formation.sql` dans le SQL Editor de ce projet, puis déployez `formation-pay` dessus. Les passages ci-dessous sur « formation-mobile » et sur la copie des inscriptions (PsMirror) sont remplacés par cette note.

# Formation Mobile

Application Android native en Java pour une formation mobile. Le profil personnel reste sur l'appareil; la progression pédagogique est synchronisée avec Supabase après vérification de l'e-mail.

## Compte et accès payant

- **Inscription / connexion** : e-mail + mot de passe (6 caractères minimum) via Supabase Auth. Plus de code OTP. La confirmation par e-mail doit être **désactivée** dans Supabase (Authentication → Sign In / Providers → Email → « Confirm email » désactivé). Après connexion, les jetons de session sont chiffrés avec Android Keystore; le nom, le prénom et la photo restent dans le stockage privé Android.
- **Paiement obligatoire** : après l'inscription, l'élève ne voit aucun cours tant qu'il n'a pas payé (écran `PaymentActivity`). Il choisit son pays (Bénin par défaut) puis son réseau Mobile Money (liste fournie par SebPay pour ce pays), saisit son numéro (indicatif ajouté automatiquement) et choisit où envoyer l'argent. Le montant est converti dans la devise de son pays. Le paiement est toujours reçu au Bénin sur **MTN Bénin 0167924076** (fixé côté serveur, plus de choix pour l'élève).
- **Côté serveur** : la fonction Edge `formation-pay` **appelle la fonction `sebpay` du projet Ps-main (Kouamépay)** au lieu de parler directement à SebPay. Ps-main encaisse (`collect`), enregistre la transaction dans sa base (`sebpay_transactions`), confirme avec son webhook et verse automatiquement le net sur MTN Bénin. `formation-pay` enregistre le paiement de l'élève (`formation_paiements`) et active `acces_formation` dès que Ps-main confirme (suivi toutes les 5 s dans l'app, et à la réouverture). Commission, relais à IP fixe et clés SebPay sont ceux de Ps-main : plus rien à configurer côté SebPay pour Patfome. Le prix et le numéro MTN restent dans `formation_config`.

### Liaison avec Ps-main (à faire une fois)

1. Dans le projet Ps-main (Supabase accords-flat), créez un utilisateur dédié (Authentication > Users), par exemple `formation@…`, puis validez-le dans l'app Ps-main (rôle « agent » suffit : il encaisse et ne voit que ses transactions).
2. Dans le projet **formation-mobile** : Edge Functions > Secrets, ajoutez `PS_EMAIL` et `PS_PASSWORD` (les identifiants de ce compte). Facultatif : `PS_URL` et `PS_ANON_KEY` (par défaut ceux de Ps-main).
3. Redéployez `formation-pay`.

### Administrateur (table `formation_admins`)

**Le compte dont l'e-mail est `formation_config.admin_email` (sossoukouam@gmail.com, le même administrateur que Ps-main) devient administrateur, ou à défaut le premier compte créé** (déclencheur `formation_first_admin` sur `auth.users`) ; les suivants sont des élèves. L'admin se connecte comme un élève (e-mail + mot de passe) et accède aux cours sans payer : `formation-pay` renvoie `paid: true` et `admin: true` pour tout compte listé dans `public.formation_admins`. Migration : `supabase/migrations/20261203100000_formation_admins.sql` (exécuter une fois, puis redéployer `formation-pay`). **Créez votre compte (sossoukouam@gmail.com) tout de suite après la migration, avant de diffuser l'APK.** Pour ajouter un autre admin, ou si le compte existe déjà :

```sql
insert into public.formation_admins (user_id, email)
select id, email from auth.users where lower(email) = lower('autre@email.com') on conflict do nothing;
```

### Mêmes inscriptions dans Patfome et Ps-main

À l'inscription (ou à la première connexion) dans Patfome, le même compte (même e-mail, même mot de passe) est aussi créé dans le projet Ps-main (`PsMirror.java`, meilleur effort, sans bloquer l'élève). Dans Ps-main ces comptes arrivent « en attente de validation » : ils ne peuvent rien faire tant que l'administrateur de Ps-main ne les valide pas. L'administrateur est le même compte (même e-mail) dans les deux projets.

### Espace administrateur

Profil → « 👑 Espace administrateur » (visible seulement pour l'admin) : compteurs (inscrits, payés, sans paiement, total encaissé), filtres **Tous / Payés / Sans paiement**, recherche par e-mail ou nom, et pour chaque élève : statut, date d'inscription, dernière connexion, date et montant du paiement, pays/réseau, état du versement. Sur chaque élève non payé, le bouton « ✔ Valider l'accès aux cours » (action `admin_validate`) lui ouvre les cours à la main : utile si l'encaissement a réussi mais que le versement a échoué ou que le paiement n'a pas été synchronisé. Quand l'encaissement réussit, l'accès est déjà activé automatiquement même si le versement échoue ; un ⚠ « Versement à vérifier » signale alors le transfert à refaire. Les données viennent de l'action `admin_list` de `formation-pay`, qui vérifie côté serveur que l'appelant est dans `formation_admins` (redéployer la fonction après mise à jour).

## Profil enregistré dans la base

À l'inscription, à la connexion et à chaque ouverture, `ProfilSync.java` enregistre dans `public.formation_profils` le nom, le prénom, l'e-mail, la formation, le pays et la dernière connexion ; la photo (réduite à 512 px) va dans le bucket privé `formation-photos` (`<user_id>/photo.jpg`). Sur un nouveau téléphone, la connexion restaure automatiquement nom, prénom et photo. Migration : `supabase/migrations/20261203200000_formation_profils.sql` (déjà appliquée sur Ps-main). RLS : chaque élève ne voit que son profil et sa photo.

## Synchronisation de la progression

Après connexion, l'application synchronise les meilleures notes, les sections terminées, le vocabulaire appris et la série de jours avec `public.learner_progress`. Les modifications faites hors ligne restent sur l'appareil et seront renvoyées au prochain démarrage ou changement de progression. En cas de modification depuis plusieurs appareils, la meilleure note est conservée et les changements de cases utilisent leur date de modification. La réinitialisation de progression est également synchronisée.

Le projet Supabase **formation-mobile** (`jhvvqjincegjhvpfpqyy`, région eu-west-3) est intégré par défaut dans `build.gradle` : l'URL et la clé publique **publishable** sont déjà dans l'APK, rien à ajouter. La migration `supabase/migrations/20261202000000_learner_progress.sql` est déjà appliquée sur ce projet. La table `public.learner_progress` est protégée par RLS : un compte ne peut lire ou modifier que sa propre ligne, liée à `auth.users.id`. N'ajoutez jamais de clé `service_role` dans l'application.

### Configuration Supabase (une seule fois)

1. Authentication → Sign In / Providers → Email : désactivez « Confirm email ».
2. Liaison avec Ps-main : voir ci-dessus (secrets `PS_EMAIL` et `PS_PASSWORD`). Les clés SebPay ne sont plus nécessaires dans ce projet.

Pour utiliser un autre projet, définissez `SUPABASE_URL` et `SUPABASE_PUBLISHABLE_KEY` dans `local.properties`, en variables d'environnement ou en propriétés Gradle : elles remplacent les valeurs par défaut.



## Compilation

Ouvrir ce dossier comme projet Gradle dans Android Studio avec JDK 17 et Android SDK 34. Le projet utilise Android Gradle Plugin 8.5.2. La CI GitHub compile l'APK; les valeurs Supabase par défaut sont déjà incluses dans l'APK.
