ProArt Templates (Android)  -  version 1.1
==========================================
The phone version of the ProArt Chrome extension. It works inside the Facebook and Messenger apps:
a gold ✨ button appears above the message box and the comment box. Pick a template and it is typed
into the box with the person's name filled in. Same templates, same shortcuts, same pictures.

WHAT IS IN IT
- Your default templates (the same set as the extension), comment templates, categories and colours.
- {Name} is picked from the chat on screen. Tap "Name" in the panel to type it yourself if needed.
- Suggested replies in chats and suggested comments on posts (free, built in, no account, no API).
- Shortcuts: type /bday (or any shortcut) in a box and tap the chip that appears above it.
- Pictures: add up to 5 pictures to a template. They are saved inside the app and go with the message.
- Backup: Export saves a .json file (with pictures). Import accepts that file, and also a backup from the
  Chrome extension. Reset brings back the default templates.

BUILD THE APK (no coding needed)
1. Create a free account at github.com and make a new PRIVATE repository (any name).
2. Upload everything from this folder into it, including the hidden ".github" folder.
   If ".github" does not upload: in the repository choose Add file > Create new file, type
   .github/workflows/build.yml as the name, and paste the contents of build.yml from this folder.
3. Open the Actions tab. The "Build APK" run starts by itself (or press Run workflow).
   It takes about 5 minutes. A green tick means it worked.
4. Open the finished run and download "ProArt-Templates-APK" at the bottom. Unzip it: app-debug.apk is inside.
   A red cross means the build failed: open the run and send the error text to Claude.

(Or open this folder in Android Studio and press Build > Build APK.)

INSTALL
1. Copy app-debug.apk to the phone and open it. Allow "install unknown apps" for your file manager or browser.
   If Play Protect warns, choose "More details > Install anyway".
   Installing over an older version keeps your templates.
2. Open ProArt Templates. Tap "Allow restricted settings" > the three dots > "Allow restricted settings".
3. Tap "Turn on helper", choose ProArt Templates helper and switch it on.
4. Open Facebook or Messenger, tap a message box or comment box and tap the gold button above it.
   If you already used an older version and want the new default templates, tap "Reset" in the app
   (export a backup first if you want to keep your own).

PICTURES: HOW THEY WORK, AND THE LIMITS
When a template has pictures, the app types the text, then puts the picture on the clipboard and pastes
it into the box, which Facebook and Messenger treat as an attachment. It then checks whether a picture
preview appeared. If it did, you tap Send (or the Send button in the panel sends it for you).
If it did not, nothing is sent. A small bar appears with a Share button that opens Android's share menu
with the picture(s) and the text, so you can pick Messenger and the person yourself.
Whether the paste works depends on the Facebook/Messenger version on your phone, so try it once with a
template that has a picture before relying on it.

NOTES
- The helper only reads the Facebook and Messenger screens, and only to find the name and suggest replies.
  Nothing leaves the phone.
- Comments: "React (Like) together with a comment" is experimental. Facebook changes its screens often.
- Auto-send is off by default (Settings in the app).
