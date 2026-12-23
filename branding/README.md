# Savah branding

| File | Use |
|---|---|
| `savah-logo-original.png` | The supplied logo, black on white. Source for everything else. |
| `savah-logo-black.svg`, `savah-logo-white.svg`, `savah-logo-on-white.svg` | Vector logo (traced from the original), transparent or on white. |
| `savah-logo-black-transparent-1024w.png`, `savah-logo-white-transparent-1024w.png` | Transparent PNGs. |
| `savah-banner.png` | Wide white banner at the top of the project README. |
| `savah-icon-preview-512.png`, `savah-icon-monochrome-preview-512.png` | How the launcher icon and the themed icon look. |

The app's own icons are vector drawables in `app/src/main/res/drawable`: `ic_launcher_fg.xml` (adaptive foreground, black mark),
`ic_launcher_bg.xml` (white), `ic_launcher_mono.xml` (themed icon), `ic_logo*.xml` (in-app and notification marks) and
`splash_logo*.xml` (launch screen). To change the logo, trace the new artwork to a single path and replace the `pathData` in those files.
