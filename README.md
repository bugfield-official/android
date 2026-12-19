# Bugfield Android

OF (Global) Android client for [Bugfield](https://github.com/bugfield-official/bugfield) servers.

## Playing

1. Open the app and choose a server.
2. Register, or log in.
3. Tap **Start**.

## Translating

The app shows the phone's language when it has it, and English otherwise. Most texts come from the launcher, so translate that first: see [Translating](https://github.com/bugfield-official/launcher#translating) in the launcher's README.

The app's own texts are in `app/locales/`. The steps add Indonesian (`id`) as an example.

First [clone the repositories](#1-clone-the-repositories), and run the commands in the `BugfieldAndroid` folder.

### 1. Copy the English file

```sh
cp -r app/locales/en app/locales/id
```

### 2. Translate it

Open `app/locales/id/app.ftl` and translate the text after each `=`. Keep the name before it and everything in `{ }`.

### 3. Build it

```sh
app/build.sh
```

The build reads every language and stops at a damaged text, naming it.

## Building and Installing

If you want to build the app yourself, you'll need a JDK (11 or newer), `uv` and `adb`.

### 1. Clone the Repositories

The app shares its texts with the launcher, so clone both. The steps clone into your home directory. You can clone somewhere else if required.

```sh
git clone https://github.com/bugfield-official/launcher ~/BugfieldLauncher
git clone https://github.com/bugfield-official/android ~/BugfieldAndroid
cd ~/BugfieldAndroid
```

### 2. Prepare the files

Make a work folder with:

- `sdk/`: `android.jar`, `r8.jar` and `apksig.jar`
- `base/`: the game's `base.apk`, unpacked

Make a `kit/` folder in the repository with any of these, all optional:

- `servers.txt`: the servers the app lists
- `home.jpg` and `logo.png`: the login screen's pictures
- `icon.png`: the app's icon, a square picture of 192 pixels or more
- `main.bundle`: your own version of the game's start-up screens
- `font/`: `regular` and `bold` font files

You also need a signing key, as a `.p12` file.

### 3. Build it

```sh
export BUGFIELD_ANDROID_WORK=<work folder>
export BUGFIELD_ANDROID_APK=<folder with the game's base.apk and split_config.arm64_v8a.apk>
export BUGFIELD_ANDROID_KIT=~/BugfieldAndroid/kit
export BUGFIELD_LAUNCHER=~/BugfieldLauncher
export BUGFIELD_KEY=<key file> BUGFIELD_KEY_ALIAS=<key name> BUGFIELD_KEY_PASSWORD=<password>
app/build.sh
```

The app is `build/bugfield.apk` in the work folder. Every setting is explained at the top of `app/build.sh`.

Raise the number in `app/version` for every release: phones with an older number are offered the update.

### 4. Install it on your phone

Connect your phone:

```sh
app/build.sh install
```
