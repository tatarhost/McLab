# McLab — Minecraft Mod Studio

McLab is a dark, monochrome Windows desktop workspace for designing Minecraft UI mods.

## Download the Windows build
Open the **Actions** tab, select the latest successful **Build McLab for Windows** run, and download the **McLab-Windows** artifact. It contains:
- `McLab.exe` — Windows application
- `McLab-Windows.zip` — application, logo, and source bundle
- `McLab-Source.zip` — complete source project

## Features
- Visual Minecraft title-screen editor with drag-to-move controls and a live property inspector.
- Built-in file and code editor.
- Workspace save/open and ZIP export.
- Fabric client-mod starter generation for Minecraft 1.21.1 / Java 21.
- Custom monochrome voxel logo and Windows app icon.

## Build locally
1. Download the `McLab-Source.zip` file from the successful Actions artifact.
2. Extract it and open the `McLab` folder.
3. Run `launch.bat` to start from source or `build.bat` to create `dist\McLab.exe`.

The preview is a design canvas, not a live Minecraft renderer. McLab exports a Fabric starter mod based on the layout; it does not patch a running game process.
