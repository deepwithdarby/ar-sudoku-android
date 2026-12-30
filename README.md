# AR Sudoku (Native Android)

A 100% native Android (Kotlin + CameraX + TensorFlow Lite) port of [`atomic14/ar-browser-sudoku`](https://github.com/atomic14/ar-browser-sudoku) — no WebView, no PWA.

## Pipeline
1. **CameraX `ImageAnalysis`** (`YUV_420_888`) extracts the greyscale luminance (Y) plane and rotates it upright.
2. **Adaptive Thresholding** using a summed-area table (integral image) box blur.
3. **Largest Connected Component** flood-fill to locate the Sudoku grid border.
4. **Corner Detection & Homography** (8×8 Gaussian elimination in pure Kotlin) to warp the grid to `900×900`.
5. **Digit Extraction & TFLite OCR** (20×20 CNN converted from `model/trained.model` during CI).
6. **Sudoku Solver** using Knuth's Algorithm X + Dancing Links (DLX).
7. **AR Overlay** drawing the detected grid and solved digits projected back into camera space, with **flashlight toggle** and **freeze-frame toggle**.

## Build via GitHub Actions
Push to `main` or trigger the **Build Android Debug APK** workflow manually in the **Actions** tab to generate `ar-sudoku-debug-apk`.
