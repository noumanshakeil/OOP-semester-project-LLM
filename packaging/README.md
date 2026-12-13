# Windows installer

Build this on a Windows PC. There is no GitHub Actions workflow and no release artifact in the repository. The script does not write to `C:`, `%USERPROFILE%`, or `Program Files`.

Put a portable JDK 17+ (JDK 21 is the match for WiX 3), Apache Maven, and the WiX 3.14 binaries on the same drive as the checkout. jpackage on JDK 17–21 needs WiX 3 (`candle.exe` and `light.exe`). WiX 4 will not work.

```powershell
powershell -ExecutionPolicy Bypass -File packaging\build-installer.ps1 `
  -BuildRoot D:\dev\qsx-build `
  -JavaHome D:\tools\jdk-21 `
  -MavenHome D:\tools\apache-maven-3.9.9 `
  -WixBin D:\tools\wix314
```

`-BuildRoot` defaults to `<drive of this repo>\dev\qsx-build`. If the checkout itself is on `C:`, the script stops until you pass a root on another drive. The path must not contain spaces.

The script sets `JAVA_HOME` to the JDK you pass in, so Maven and jpackage use that JDK. Most build files go under `-BuildRoot`. Maven still writes the shaded jar into the checkout:

| Path | What |
|---|---|
| `m2` | Maven local repository (`-Dmaven.repo.local`) |
| `tmp` | `TEMP` and `TMP` |
| `home` | `user.home` / `USERPROFILE` for the Maven and jpackage processes only |
| `jpackage-tmp` | `jpackage --temp`, emptied again before the portable image is built |
| `<repo>\target` | Maven output, including `quizsecurex.jar`. `-Dproject.build.directory` does not move this, so the script reads the jar from the checkout. |
| `dist-installer` | `QuizSecureX-Setup-<version>.exe` and the portable zip |
| `app-image` | The unpacked runtime image that the zip is made from. Before that step the script deletes only `<BuildRoot>\app-image\QuizSecureX`, and only after checking the path is that folder inside `-BuildRoot`. jpackage will not overwrite an application directory that is already there. |

`<version>` is read from `pom.xml`. The installer bundles its own Java runtime, adds a Start Menu entry and a desktop shortcut, installs per user (no administrator), and uses upgrade UUID `6f1e2d3c-4b5a-4968-8c7d-1a2b3c4d5e6f`. The icon is `packaging/quizsecurex.ico`.

The exe is not code-signed. SmartScreen shows a warning; choose More info, then Run anyway.

When a person runs the installed app, data is still created in `%USERPROFILE%\.quizsecurex`. That is the app, not the build. The first launch shows a teacher invite code that exists only in that folder.
