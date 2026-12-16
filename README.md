# McLab — Minecraft Mod Studio

McLab is a dark, monochrome Windows desktop workspace for designing Minecraft UI mods.

## Get the Windows app
Open the **Actions** tab, select the latest successful **Build McLab for Windows** run, then download the **McLab-Windows** artifact. It contains `McLab.exe` and a ready-to-use ZIP package.

## Features
- Visual Minecraft title-screen editor with drag-to-move controls and a live property inspector.
- Built-in file and code editor.
- Workspace save/open and ZIP export.
- Fabric client-mod starter generation for Minecraft 1.21.1 / Java 21.
- Custom monochrome voxel logo and Windows app icon.

## Source
The complete source bundle is committed as [McLab-Source.zip](./McLab-Source.zip). It includes the Python app, assets, tests, Windows launcher/build scripts, and its own workflow.

## Build locally
1. Download and extract `McLab-Source.zip`.
2. Open the `McLab` folder.
3. Run `launch.bat` to start from source or `build.bat` to create `dist\McLab.exe`.

The preview is a design canvas, not a live Minecraft renderer. McLab exports a Fabric starter mod based on the layout; it does not patch a running game process.
