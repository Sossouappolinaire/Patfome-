# Formation Mobile

Application Android native en Java pour une formation mobile, avec un profil et une progression conservés sur l'appareil.

## Authentification par e-mail

Supabase Auth envoie et vérifie un code OTP à six chiffres. Le code n'est jamais affiché ni stocké par l'application. Le PIN/mot de passe local reste sur le téléphone et n'est pas envoyé à Supabase. Le nom, le prénom, la photo et la progression restent également dans le stockage privé Android; seul le compte e-mail et sa vérification sont gérés par Supabase.

### Configuration Supabase

1. Créez un projet Supabase et activez l'authentification par e-mail.
2. Dans **Authentication → Email Templates**, ajoutez `{{ .Token }}` au modèle **Magic link or OTP** et au modèle **Confirm signup** pour recevoir un code numérique plutôt qu'un lien.
3. À la racine du projet, ajoutez les valeurs suivantes dans le fichier local `local.properties` (ne le committez pas) :

   ```properties
   SUPABASE_URL=https://<project-ref>.supabase.co
   SUPABASE_PUBLISHABLE_KEY=<sb_publishable_...>
   ```

   Le projet accepte aussi ces noms comme propriétés Gradle ou variables d'environnement. Utilisez uniquement la clé publique **publishable** côté Android. Ne mettez jamais une clé `service_role` ou une clé secrète dans l'application.

4. Pour envoyer des e-mails aux utilisateurs en production, configurez un fournisseur SMTP personnalisé dans Supabase; l'envoi par défaut est limité pour les tests.

Les comptes locaux existants doivent saisir leur e-mail et leur PIN puis confirmer un premier code Supabase. Cela crée ou retrouve le compte e-mail distant sans transférer le profil local.

## Compilation

Ouvrir ce dossier comme projet Gradle dans Android Studio avec JDK 17 et Android SDK 34. Le projet utilise Android Gradle Plugin 8.5.2. La CI GitHub compile l'APK; les valeurs Supabase ne sont pas nécessaires pour compiler, mais le sont pour envoyer et vérifier des codes depuis l'application.
