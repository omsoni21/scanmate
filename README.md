
# 📄 ScanMate - Smart Document Scanner & OCR PDF Creator

<p align="center">
  <img src="app/src/main/res/drawable/scanmate_icon_fg.png" width="120" alt="ScanMate Logo"/>
</p>

<p align="center">
  <b>A modern, privacy-first Android application for auto document edge detection, on-device OCR text extraction, image capture, and instant multi-page PDF generation.</b>
</p>

<p align="center">
  <a href="https://github.com/omsoni21/scanmate/raw/main/app/build/outputs/apk/debug/app-debug.apk">
    <img src="https://img.shields.io/badge/Download_Latest_APK-v1.0_Release-2ea44f?style=for-the-badge&logo=android&logoColor=white" alt="Download APK" />
  </a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android_7.0%2B_(API_24%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Platform" />
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Language" />
  <img src="https://img.shields.io/badge/UI-Jetpack_Compose_&_Material_3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="UI" />
  <img src="https://img.shields.io/badge/OCR-ML_Kit_On--Device-FF6F00?style=flat-square&logo=google&logoColor=white" alt="OCR" />
  <img src="https://img.shields.io/badge/License-MIT-blue.style=flat-square" alt="License" />
</p>

---

## 📥 Download App (APK)

Get the latest ready-to-install Android APK directly:

| Build Type | Download Link | File Size | Description |
| :--- | :--- | :--- | :--- |
| **🚀 Latest Release APK** | [**Download ScanMate.apk** 📥](https://github.com/omsoni21/scanmate/raw/main/app/build/outputs/apk/debug/app-debug.apk) | ~73 MB | Direct ready-to-install Android APK with Google ML Kit Document Scanner & 4-corner auto detection |

> 💡 **Tip:** After downloading on your Android device, enable *"Install from Unknown Sources"* if prompted.

---

## 📸 App Screenshots & Real Functional Screens

<div align="center">

| 1️⃣ Live Edge & Camera | 2️⃣ Crop & Perspective | 3️⃣ On-Device OCR Text | 4️⃣ Multi-Page PDF Editor | 5️⃣ Document Library |
|:---:|:---:|:---:|:---:|:---:|
| <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/camera_scan.png" width="185" alt="Camera Scan"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/crop_screen.png" width="185" alt="Crop Screen"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/ocr_text.png" width="185" alt="OCR Text"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/pdf_editor.png" width="185" alt="PDF Editor"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/library.png" width="185" alt="Library"/> |
| *Auto Edge & ML Kit* | *4-Corner Straightening* | *100% Offline Text Extraction* | *Page Reordering & Filters* | *Vault & Custom Folders* |

</div>

---

## 🌟 Key Features

- 🔍 **Auto Document Edge & Shape Detection**
  - Real-time automatic document boundary detection using edge algorithms.
  - Perspective transformation & 4-point quadrilateral cropping.

- 📝 **On-Device OCR Text Extraction**
  - High-accuracy text recognition powered by **Google ML Kit Text Recognition**.
  - 100% offline text extraction — no internet required, protecting privacy.
  - Copy, edit, or share extracted text instantly.

- 📸 **Intelligent Camera (CameraX)**
  - Real-time live preview with grid overlay, flash controls, and pinch-to-zoom.
  - Auto-focus metering on tap.
  - Import existing images directly from your device gallery.

- 🎨 **Multi-Page Image Editor & Filters**
  - Page reordering with drag-and-drop.
  - Image enhancements: Magic Color, Grayscale, B&W, Contrast & Brightness adjustment.
  - Rotation (90°, 180°, 270°) and flip tools.

- 📄 **High-Quality PDF Generator & Viewer**
  - Convert multi-page scanned pages into high-resolution PDF files.
  - Page orientation (Portrait/Landscape), custom paper sizes (A4, Letter, Auto).
  - PDF compression & optional password encryption via PDFBox.
  - Built-in PDF reader with pinch-to-zoom.

- 📂 **Folder & Vault Management**
  - Categorize scans into custom folders (Work, Personal, Receipts, Education).
  - Search documents by title, tag, or extracted OCR text.
  - Storage statistics & battery-saver mode support.

---

## 🛠️ Tech Stack & Architecture

- **Language:** Kotlin 2.0+
- **Architecture:** MVVM + Repository Pattern + Clean Architecture
- **UI:** Jetpack Compose, Material 3, Navigation Compose
- **Camera API:** AndroidX CameraX (Preview, ImageCapture, ImageAnalysis)
- **OCR Engine:** Google ML Kit Text Recognition (Latin)
- **PDF Engines:** Native `android.graphics.pdf.PdfDocument` & Apache `PDFBox-Android`
- **Database & Storage:** Room Database + DataStore Preferences + Android Internal File Storage
- **Dependency Injection:** Hilt (Dagger)
- **Asynchronous Work:** Kotlin Coroutines & Flow

---

## 📁 Directory Structure

```text
scanmate/
 ├── app/
 │    ├── src/main/java/com/example/
 │    │    ├── data/          # Room DB, DAOs, OCR Engine, PDF Generator, Storage
 │    │    ├── di/            # Hilt Dependency Injection Modules
 │    │    ├── domain/        # Domain Models & Business Logic
 │    │    └── ui/            # Jetpack Compose Screens, ViewModels & Components
 │    │         ├── scanner/  # CameraX Scanner Screen
 │    │         ├── editor/   # Crop & Page Enhancement Screens
 │    │         ├── viewer/   # PDF Viewer & Reader
 │    │         ├── folders/  # Folder Management
 │    │         └── theme/    # Material 3 Color Schemes & Typography
 ├── docs/
 │    └── screenshots/        # Application Screenshots
 └── README.md
```

---

## 📄 License
This project is licensed under the **MIT License** - see the [LICENSE](LICENSE) file for details.

---

<p align="center">
  Made with ❤️ for privacy-focused document scanning & fast PDF creation.
</p>
