# 📄 ScanMate - Smart Document Scanner & OCR PDF Creator

<p align="center">
  <img src="app/src/main/res/drawable/scanmate_icon_fg.png" width="120" alt="ScanMate Logo"/>
</p>

<p align="center">
  <b>A modern, privacy-first Android application for auto document edge detection, perspective correction, on-device OCR text extraction, and instant multi-page PDF generation.</b>
</p>

<p align="center">
  <a href="https://github.com/omsoni21/scanmate/raw/main/app/build/outputs/apk/debug/app-debug.apk">
    <img src="https://img.shields.io/badge/Download_Latest_APK-v1.1_Updated_Build-2ea44f?style=for-the-badge&logo=android&logoColor=white" alt="Download APK" />
  </a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android_7.0%2B_(API_24%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Platform" />
  <img src="https://img.shields.io/badge/Language-Kotlin_2.0%2B-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Language" />
  <img src="https://img.shields.io/badge/UI-Jetpack_Compose_&_Material_3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="UI" />
  <img src="https://img.shields.io/badge/OCR-ML_Kit_On--Device-FF6F00?style=flat-square&logo=google&logoColor=white" alt="OCR" />
  <img src="https://img.shields.io/badge/License-MIT-blue.style=flat-square" alt="License" />
</p>

---

## 📥 Download App (APK)

Get the latest updated, ready-to-install Android APK directly from GitHub:

| Build Type | Download Link | File Size | Highlights |
| :--- | :--- | :--- | :--- |
| **🚀 ScanMate v1.1 Latest Release** | [**Download ScanMate.apk** 📥](https://github.com/omsoni21/scanmate/raw/main/app/build/outputs/apk/debug/app-debug.apk) | ~29 MB | Lightweight Build with Pure Kotlin Edge Detection, ML Kit Text Recognition & ProGuard R8 Shrinking |

> 💡 **Installation Tip:** Tap the download link above on your Android phone. Once downloaded, open the file and tap *"Install"* (enable *"Install from Unknown Sources"* if prompted by your browser).

---

## 📸 App Screenshots & Real Functional Screens

<div align="center">

| 1️⃣ Live Scanner | 2️⃣ Corner Crop & Perspective | 3️⃣ On-Device OCR Text | 4️⃣ Multi-Page PDF Editor | 5️⃣ Document Vault |
|:---:|:---:|:---:|:---:|:---:|
| <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/camera_scan.png" width="185" alt="Camera Scan"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/crop_screen.png" width="185" alt="Crop Screen"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/ocr_text.png" width="185" alt="OCR Text"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/pdf_editor.png" width="185" alt="PDF Editor"/> | <img src="https://raw.githubusercontent.com/omsoni21/scanmate/main/docs/screenshots/library.png" width="185" alt="Library"/> |
| *Auto Edge & CameraX* | *4-Corner Straightening* | *100% Offline OCR* | *Filters & Page Order* | *Folder Organization* |

</div>

---

## 🌟 Key Features

- 📐 **Smart Auto Document & Book Detection**
  - Advanced multi-threshold region contour analysis combined with Google ML Kit text block enclosure.
  - Automatically identifies all 4 document corners while filtering out background surfaces (beds, blankets, tables, floors, hands).
  - Automatically applies perspective matrix transformation (`Matrix.setPolyToPoly`) to straighten angled documents without cutting off text or edges.

- 📝 **100% Offline On-Device OCR Text Extraction**
  - Instant text recognition powered by bundled **Google ML Kit Text Recognition**.
  - Zero cloud dependence — all text processing is performed locally on your device for complete privacy.
  - One-tap text copying, editing, and text search across documents.

- 📸 **CameraX Scanner & Gallery Import**
  - Real-time viewfinder with grid overlay, flash controls, and pinch-to-zoom.
  - Auto-focus metering on touch.
  - Import multiple document images simultaneously from your device gallery.

- 🎨 **Enhancement Filters & Multi-Page Editing**
  - 7 professional document filters: Magic Document Clean, Adaptive B&W Thresholding, Grayscale, High Contrast, Auto Contrast Stretch, Color, and Original.
  - Adjust brightness, contrast, and unsharp-mask sharpness.
  - Drag-and-drop page reordering, page rotation (90°, 180°, 270°), and deletion.

- 📄 **High-Quality PDF Generator & Reader**
  - Convert single or multi-page scans into high-resolution PDF documents.
  - Custom paper formatting (A4, Letter, Auto), orientation (Portrait/Landscape), and quality settings.
  - Built-in PDF viewer with zoom and page navigation.

- 📂 **Folder & Vault Management**
  - Categorize scans into custom folders (Work, Personal, Receipts, Education).
  - Full-text search by title, tags, or extracted document content.
  - Intelligent battery-saver mode support.

---

## 🛠️ Tech Stack & Architecture

- **Language:** Kotlin 2.0+
- **Architecture:** MVVM + Repository Pattern + Clean Architecture
- **UI Framework:** Jetpack Compose, Material 3, Navigation Compose
- **Camera API:** AndroidX CameraX (Preview, ImageCapture, ImageAnalysis)
- **Computer Vision & OCR:** Pure Kotlin Sobel & Luminance Region Analysis + Google ML Kit Text Recognition (Latin)
- **PDF Engines:** Native `android.graphics.pdf.PdfDocument` & Apache `PDFBox-Android`
- **Database & Storage:** Room Database + DataStore Preferences + Android Internal Storage
- **Dependency Injection:** Hilt (Dagger)
- **Concurrency:** Kotlin Coroutines & Flow

---

## 📁 Project Structure

```text
scanmate/
 ├── app/
 │    ├── build/outputs/apk/debug/
 │    │    └── app-debug.apk    # Ready-to-install Android APK
 │    ├── src/main/java/com/example/
 │    │    ├── data/            # Room DB, DAOs, OCR Engine, Edge Detection, PDF Generator
 │    │    ├── di/              # Hilt Dependency Modules
 │    │    ├── domain/          # Domain Models & Business Logic
 │    │    └── ui/              # Jetpack Compose Screens, ViewModels & Components
 │    │         ├── scanner/    # CameraX Viewfinder & Frame Analysis
 │    │         ├── editor/     # 4-Corner Crop & Filter Controls
 │    │         ├── viewer/     # PDF Viewer
 │    │         └── home/       # Home Dashboard & Document Library
 ├── docs/
 │    └── screenshots/          # Application Screenshots
 └── README.md
```

---

## 📄 License
This project is licensed under the **MIT License** - see the [LICENSE](LICENSE) file for details.

---

<p align="center">
  Made with ❤️ for fast, privacy-first document scanning & PDF creation.
</p>
