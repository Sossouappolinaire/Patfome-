# Formation Mobile

Application Android native en Java pour une formation mobile. Le profil personnel reste sur l'appareil; la progression pédagogique est synchronisée avec Supabase après vérification de l'e-mail.

## Authentification par e-mail

Supabase Auth envoie et vérifie un code OTP à six chiffres. Le code n'est jamais affiché ni stocké par l'application. Le PIN/mot de passe local reste sur le téléphone et n'est pas envoyé à Supabase. Après vérification, les jetons de session sont chiffrés avec une clé conservée dans Android Keystore. Le nom, le prénom et la photo restent dans le stockage privé Android.

## Synchronisation de la progression

Après connexion, l'application synchronise les meilleures notes, les sections terminées, le vocabulaire appris et la série de jours avec `public.learner_progress`. Les modifications faites hors ligne restent sur l'appareil et seront renvoyées au prochain démarrage ou changement de progression. En cas de modification depuis plusieurs appareils, la meilleure note est conservée et les changements de cases utilisent leur date de modification. La réinitialisation de progression est également synchronisée.

Avant d'utiliser la synchronisation, exécutez une fois le fichier `supabase/migrations/20261202000000_learner_progress.sql` dans **Supabase → SQL Editor**. La table est protégée par RLS : un compte ne peut lire ou modifier que sa propre ligne, liée à `auth.users.id`. N'ajoutez jamais de clé `service_role` dans l'application.

### Configuration Supabase

1. Créez un projet Supabase et activez l'authentification par e-mail.
2. Dans **Authentication → Email Templates**, ajoutez `{{ .Token }}` au modèle **Magic link or OTP** et au modèle **Confirm signup** pour recevoir un code numérique plutôt qu'un lien.
3. À la racine du projet, ajoutez les valeurs suivantes dans le fichier local `local.properties` (ne le committez pas) :

   ```properties
   SUPABASE_URL=https://<project-ref>.supabase.co
   SUPABASE_PUBLISHABLE_KEY=<sb_publishable_...>
   ```

   Le projet accepte aussi ces noms comme propriétés Gradle ou variables d'environnement. Utilisez uniquement la clé publique **publishable** côté Android. Ne mettez jamais une clé `service_role` ou une clé secrète dans l'application.

   Pour les APK créés par GitHub Actions, définissez la variable de dépôt `SUPABASE_URL` et le secret `SUPABASE_PUBLISHABLE_KEY` dans **Settings → Secrets and variables → Actions**. Le workflow les transmet à Gradle sans les écrire dans le dépôt.

4. Pour envoyer des e-mails aux utilisateurs en production, configurez un fournisseur SMTP personnalisé dans Supabase; l'envoi par défaut est limité pour les tests.

Les comptes locaux existants doivent saisir leur e-mail et leur PIN puis confirmer un premier code Supabase. Cela crée ou retrouve le compte e-mail distant; la première connexion fusionne ensuite la progression locale avec celle du compte distant sans transférer le profil local.

## Compilation

Ouvrir ce dossier comme projet Gradle dans Android Studio avec JDK 17 et Android SDK 34. Le projet utilise Android Gradle Plugin 8.5.2. La CI GitHub compile l'APK; les valeurs Supabase ne sont pas nécessaires pour compiler, mais le sont pour envoyer et vérifier des codes depuis l'application et synchroniser la progression.
