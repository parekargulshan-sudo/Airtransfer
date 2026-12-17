# AirTransfer

A native Android-to-Android file transfer prototype written in Kotlin.

## Current prototype

- Select files with Android's system file picker.
- Run a receiver on one phone and display its local Wi-Fi IP address.
- Connect from another phone using that IP address.
- Accept or reject incoming transfers.
- Save accepted files under `Downloads/AirTransfer`.
- Transfer data over the local network; the app does not upload files to a cloud service.

## Requirements

- Android Studio with JDK 17.
- Android SDK Platform 35.
- Both phones connected to the same Wi-Fi network.
- TCP port 8988 reachable between the phones.

## Build

Open this repository in Android Studio and let Gradle sync, then run the `app` configuration.

A GitHub Actions workflow is included to build a debug APK on pushes and pull requests. The APK is uploaded as a workflow artifact.

## Current limitations

This is an early LAN-based prototype, not yet a full Huawei Share replacement. Device discovery, Wi-Fi Direct, QR pairing, encrypted transport, robust resume support, and production-grade protocol hardening are not implemented. Only transfer files between devices and networks you control.

## Roadmap

1. Validate and harden the transfer protocol (file size limits, integrity checks, timeouts, and safe filenames).
2. Add QR-based pairing and nearby-device discovery.
3. Investigate Wi-Fi Direct / Android Nearby Connections for network-independent discovery and transfer.
4. Improve transfer queue, cancellation, speed display, and accessibility.
