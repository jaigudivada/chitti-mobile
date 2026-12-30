import glob

for pattern in ["app/src/main/**/*.xml", "*.gradle", "app/*.gradle"]:
    for path in glob.glob(pattern, recursive=True):
        with open(path, "r", encoding="utf-8") as f:
            data = f.read().lstrip()
        with open(path, "w", encoding="utf-8") as f:
            f.write(data)

yml_lines = [
    "name: Build Chitti APK",
    "on: [push, workflow_dispatch]",
    "jobs:",
    "  build:",
    "    runs-on: ubuntu-latest",
    "    steps:",
    "      - uses: actions/checkout@v4",
    "      - uses: actions/setup-java@v4",
    "        with:",
    "          distribution: 'temurin'",
    "          java-version: '17'",
    "      - uses: android-actions/setup-android@v3",
    "      - name: Accept Android SDK Licenses",
    "        run: yes | sdkmanager --licenses > /dev/null || true",
    "      - uses: gradle/actions/setup-gradle@v4",
    "        with:",
    "          gradle-version: '8.7'",
    "      - name: Build Debug APK",
    "        run: gradle assembleDebug --stacktrace",
    "      - name: Upload Chitti APK",
    "        uses: actions/upload-artifact@v4",
    "        with:",
    "          name: Chitti-Android-APK",
    "          path: app/build/outputs/apk/debug/app-debug.apk",
]

with open(".github/workflows/build-apk.yml", "w", encoding="utf-8") as f:
    f.write("\n".join(yml_lines) + "\n")

print("Fixed XML and workflow files!")
