# Build and install SunCheck Edge on Windows

## Install with USB

1. Use a phone running Android 7.0 or later. On the phone, open **Settings → About phone** and tap **Build number** seven times. Some phones put it under **Software information**. Open **Developer options** and enable **USB debugging**.
2. Connect the unlocked phone with a data-capable USB cable. Approve the **Allow USB debugging?** prompt on the phone.
3. In PowerShell, run the following commands. Update `$adb` if your Android SDK was installed elsewhere.

```powershell
Set-Location 'C:\SattyGithub\SunCheck'
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices -l
& $adb install -r .\dist\SunCheck-Edge-debug.apk
```

If ADB lists multiple devices, choose the phone’s serial and run `& $adb -s <phone-serial> install -r .\dist\SunCheck-Edge-debug.apk`. An `unauthorized` phone is waiting for the approval prompt. If it is absent, unlock it and try another data cable or switch the USB mode to **File transfer**. A signature conflict requires removing the previous installation before installing this build and removal deletes its app data.

4. Enable airplane mode, turn off Wi-Fi if Android kept it on, and cold-start the app. With just the phone connected to ADB, the cold start can be done with these commands, followed by disconnecting USB.

```powershell
& $adb shell am force-stop com.suncheck.edge
& $adb shell am start -n com.suncheck.edge/.MainActivity
```

5. Select **Replay → Step**, then **Lab** and **Model → Run device benchmark**. The results should appear while offline. Use **Export benchmark JSON** to save your phone’s measurements.

## Install directly from the phone

Copy `dist\SunCheck-Edge-debug.apk` to the phone. Open it in Files. If Android prompts, allow **Install unknown apps** for that file manager and tap **Install**. After installation, revoke that permission in Settings. Use **Settings → Apps → SunCheck Edge → Force stop**, enable airplane mode, and launch the app from the launcher.

## Rebuild from source

Install Windows x64 Python 3.12, JDK 17, Android SDK Platform 35, Build Tools 35, and Platform Tools. From the repository root:

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
Get-FileHash .\dist\SunCheck-Edge-debug.apk -Algorithm SHA256
```

Pass `-PythonExe`, `-JavaHome`, or `-AndroidSdk` for custom installation locations. For example:

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1 -JavaHome 'C:\Path\To\JDK17' -AndroidSdk 'C:\Path\To\Android\Sdk'
```

The script downloads the pinned Python dependencies, obtains the original dataset using Kaggle’s public endpoint, trains and exports both models, verifies assets, runs tests, and assembles the debug APK. If the dataset endpoint is unavailable, download the original Plant 1 generation and weather CSVs from the linked Kaggle data card, place them in `data\raw`, and rerun. The expected filenames are `Plant_1_Generation_Data.csv` and `Plant_1_Weather_Sensor_Data.csv`.

The equivalent training commands, with a populated `.venv`, are:

```powershell
& .\.venv\Scripts\python.exe ml\prepare_data.py --data-dir data\raw --out-dir data\processed
& .\.venv\Scripts\python.exe ml\train.py
& .\.venv\Scripts\python.exe ml\export_models.py
& .\.venv\Scripts\python.exe ml\evaluate.py
& .\.venv\Scripts\python.exe ml\generate_demo_assets.py
& .\.venv\Scripts\python.exe -m pytest ml\tests -q
powershell -ExecutionPolicy Bypass -File .\build.ps1 -SkipTraining
```

To build and run the actual Android instrumentation tests, connect the phone or start an emulator, then use `powershell -ExecutionPolicy Bypass -File .\build.ps1 -SkipTraining -Connected`. Gradle collects `instrumented-benchmark.json` under `android\app\build\outputs\connected_android_test_additional_output`. The Model screen exports a fresh benchmark directly on the phone.
