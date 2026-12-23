# Impression · Privacy Statement

English | [简体中文](PRIVACY.zh-CN.md)

Impression requires no account and operates no backend servers of its own. This statement explains what data the app uses, how it is used, and where it is stored, matching the in-app **Settings → About → Privacy Statement** notice.

## On-Device Real-Time Processing & Zero Raw Image Access

Eye tracking, hand tracking, and spatial sensing data (including raw camera images and spatial meshes) are processed in real time on-device by PICO OS. Impression has no access to raw camera images; neither Impression nor PICO collects or stores those raw sensor streams.

## Eye Tracking & Hand Tracking

While in Reality, Impression reads real-time gaze direction and hand joint poses solely to determine where to place a note and to recognize the **fist-then-open** gesture for toggling the Notebook window. This data is computed ephemerally in memory per frame and is never saved, uploaded, or used for analytics.

## Spatial Data & World Anchors

Impression reads only system-parsed plane geometry (walls, tabletops, floors, ceilings) and world anchor poses on-device so notes remain anchored to physical surfaces. Each note stores only its text content and spatial pose locally on your device—never raw room imagery or 3D room reconstructions—and nothing is uploaded.

## Microphone & Network

Speech-to-text is optional. Microphone permission and audio recording are requested only when you actively enable voice notes and hold to speak. Audio is transcribed in real time via PICO's online speech service; Impression does not save audio recordings and stores only the recognized text locally.

## Local Storage

All notes and preferences are stored in the app's private local directory and are excluded from system backups and device transfers. Uninstalling the app removes all data permanently.

## System Permission Dialogs

When granting permissions for the first time, the *Eye Tracking Privacy Statement*, *Spatial Data Privacy Statement*, and *Hand Tracking Privacy Statement* shown in system dialogs are provided by PICO OS to describe how the platform handles those sensor permissions.

## Revoking Permissions

You can revoke eye tracking, spatial data, hand tracking, or microphone permissions at any time in PICO system settings. Dependent features will stop working when revoked, while your existing saved notes remain intact.
