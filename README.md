# TrainTracker 🚂

TrainTracker is an Android application designed to help you log, track, and manage your train journeys. It calculates travel times, tracks accumulated distances, and offers a comprehensive history of all your trips. 

## Features
- **Quick Logging:** Add trips easily using predefined stations.
- **Direction Swapping:** Quickly reverse your "From" and "To" stations with a single tap.
- **Manual Mode:** Easily log past trips. The app remembers your last chosen date so you can quickly batch-add multiple trips for the same day.
- **History & Statistics:** View all your past trips with sorting by duration or distance. (Older trips can be filtered out from rankings while remaining visible in the full history).
- **Year Calendar:** A year-agnostic calendar running 1 January to 31 December, with a dot on every day sized and shaded by how many times you have ever travelled on that calendar day. Tap a day to see every trip behind it, from any year.
- **Automated Releases:** A CI/CD pipeline built with GitHub Actions automatically builds and releases the APK on every push to the `main` branch.

## Setup for Contributors
If you want to clone the repository, run it on another machine, or contribute new features, follow these steps:

### Prerequisites
- [Android Studio](https://developer.android.com/studio) installed.
- Git installed.

### 1. Clone the repository
```bash
git clone https://github.com/your-username/TrainTracker.git
cd TrainTracker
```

### 2. Configure the Keystore (Signature)
To build a **Release** APK, the app requires a keystore file named `traintracker.jks` in the root of the project. (For security, this file is ignored by Git and not uploaded to GitHub).

In order to securely sign the app on your local machine, you must set the passwords as environment variables, or temporarily hardcode them in `app/build.gradle.kts` if you are just testing locally.

**Using Environment Variables (Recommended):**
- **Windows (PowerShell):**
  ```powershell
  $env:KEYSTORE_PASSWORD="traintracker123"
  $env:KEY_PASSWORD="traintracker123"
  ```
- **macOS/Linux:**
  ```bash
  export KEYSTORE_PASSWORD="traintracker123"
  export KEY_PASSWORD="traintracker123"
  ```

*Note: The default keystore password created for this project is `traintracker123`.*

### 3. Open in Android Studio
- Open Android Studio and select **Open**.
- Navigate to the cloned `TrainTracker` folder.
- Allow Gradle to sync. You can now run the app in **Debug** mode directly on your emulator or physical device.

### 4. Build a Release APK locally
```bash
./gradlew assembleRelease
```
The output APK will be located at `app/build/outputs/apk/release/app-release.apk`.

## Continuous Integration (GitHub Actions)
The repository is configured to automatically create a new release on GitHub every time code is pushed to the `main` branch. 

To enable this on your own fork/repository, you must add the following **Repository Secrets** in your GitHub repository settings (`Settings` -> `Secrets and variables` -> `Actions`):

- `KEYSTORE_PASSWORD`: Set to `traintracker123`
- `KEY_PASSWORD`: Set to `traintracker123`
- `KEYSTORE_BASE64`: A Base64 encoded version of your `traintracker.jks` file.

**How to generate `KEYSTORE_BASE64`:**
Since committing the physical keystore to GitHub is a security risk, the workflow expects it as a Base64 string. Run this command in PowerShell to generate the text you need to copy and paste into the GitHub Secret:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("traintracker.jks")) | clip
```
*(This command automatically copies the huge block of text directly to your clipboard so you can paste it into GitHub!)*

The GitHub Action will decode this secret back into a physical file, use the passwords to unlock it, sign the APK, and bump the version automatically based on the Action's run number (e.g., `v1.0.1`, `v1.0.2`).

## License
MIT License
