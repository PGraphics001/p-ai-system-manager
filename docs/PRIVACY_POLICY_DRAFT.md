# P AI System Manager — Privacy Policy (Draft)

**Status:** Draft for review. Do not submit this document as the final Google Play privacy policy until the open items at the end have been verified and the policy is published at a stable public URL.

**Last updated:** 1 January 2027  
**App:** P AI System Manager  
**Contact:** support.paisystemmanager@gmail.com

## 1. Overview

P AI System Manager ("P AI", "we", "our", or "us") is an Android application that provides AI chat, account access, selected-device utilities, voice input, anti-theft features, and an encrypted file vault. This policy describes information handled by the app and its connected services.

## 2. Information handled

Depending on the features you choose to use, P AI may handle:

- **Account information:** email address and the name you provide when registering or updating your account.
- **AI chat information:** the messages you send, relevant conversation history supplied with a request, and AI responses. Chat history is stored locally by the app. Messages and the supplied context are sent to the P AI server so it can authenticate your session and request an AI response.
- **Saved memory:** information you explicitly ask P AI to remember and selected durable details extracted from conversations. Saved memories are associated with your account and stored in the P AI Supabase database.
- **Voice input:** audio is accessed when you activate a voice-input or voice-recognition feature. The app includes offline Vosk recognition; some manual speech-input flows may use Android's speech-recognition service. The exact processing route depends on the feature and the speech service available on your device.
- **Contacts and phone actions:** if you grant contacts or phone permissions and use contact-related calling features, P AI may read contact names and phone numbers to identify the contact you ask it to call. Calls are initiated through Android's phone functionality.
- **Installed-app information:** Android package visibility is used to display and launch apps installed on your device.
- **Selected files:** files you deliberately select for P AI File Vault are read so the app can encrypt them locally. The vault stores encrypted copies in the app's private storage. File contents are not sent to the P AI chat server by the File Vault implementation. The original file is not automatically deleted.
- **Device and feature settings:** local preferences needed for themes, alarms, anti-theft settings, and other app functions.

## 3. How information is used

Information is used to:
- create and authenticate your account;
- provide AI chat responses and account-linked memory;
- perform the device functions you choose to activate;
- protect and unlock your encrypted File Vault;
- maintain, troubleshoot, and secure the app and its connected services; and
- respond to support, privacy, and security requests.

## 4. Service providers and information sharing

P AI uses third-party infrastructure to provide some features:

- **Supabase** provides account authentication and storage for account-linked saved memories.
- **Vercel** hosts the P AI backend API that authenticates requests and coordinates AI chat.
- **OpenRouter** receives the chat prompt and conversation context required to generate an AI response.

These providers process information as needed to deliver their services and under their own terms and privacy practices. P AI does not sell personal information. We do not claim that third-party providers never retain or process submitted information; their own policies and service settings apply.

P AI does not send File Vault file contents to its AI chat backend as part of the File Vault encryption process.

## 5. Permissions and device access

P AI requests permissions only for features that need them. Depending on the features you use, these can include microphone, contacts, phone calls, camera/flashlight, notifications, and background operation. P AI may also ask you to enable Android device-admin access for anti-theft protection. You can review or revoke permissions in Android Settings; revoking a permission may disable the related feature.

P AI uses Android's document picker for files you select. It does not require broad access to all device storage for File Vault.

## 6. Storage and security

- Account sessions are stored using encryption backed by Android Keystore.
- Saved memories are stored in Supabase and protected by account-based access controls.
- Chat history and many feature preferences are stored locally on your device.
- File Vault encrypts selected files using AES-GCM with a key protected by Android Keystore.

No method of electronic storage or transmission is completely secure. Keep your device protected and do not share your account credentials.

## 7. Retention and deletion

Local chat history, settings, and encrypted vault files remain on your device until you delete them, clear the app's data, or uninstall the app. Clearing app data or uninstalling P AI can make encrypted vault files unrecoverable; restore or export files before doing so.

Account information and saved memories may remain in connected services while your account is active. To request access, correction, or deletion of account-related information, email **support.paisystemmanager@gmail.com** from the account email address and describe your request. We may ask for reasonable verification before acting.

**Internal release requirement:** before publication, the operator must verify and document the actual deletion procedure for Supabase Auth accounts and all account-linked records, and set a clear handling timeframe. This draft does not claim that an in-app account-deletion feature is currently available.

## 8. Children's privacy

P AI is not designed specifically for children. The app operator must confirm the intended age group and applicable child-privacy requirements before publishing this policy or distributing the app.

## 9. Changes to this policy

We may update this policy when app features, data practices, or legal requirements change. The updated policy will show a revised "Last updated" date and will be made available at the public policy URL.

## 10. Contact

For privacy questions, support, or data requests:

**P AI System Manager Support**  
support.paisystemmanager@gmail.com

---

## Publication checklist — remove this section from the public policy

1. Verify the current OpenRouter, Vercel, and Supabase retention and processing settings and link to the providers' current privacy notices where appropriate.
2. Confirm which voice-input paths are active and whether any audio leaves the device.
3. Confirm whether the MalwareBazaar hash-lookup feature is active in the released app and disclose it if applicable.
4. Implement and test account deletion, including Supabase Auth and every account-linked data store; provide the Google Play-required external deletion-request web page.
5. Decide the supported age group and complete the children's privacy review.
6. Confirm the support inbox is monitored and establish a real deletion-request response timeframe.
7. Publish the final policy at a stable, publicly accessible HTTPS URL and link it from the app and Google Play Console.
