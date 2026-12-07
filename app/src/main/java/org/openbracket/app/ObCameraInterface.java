/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.graphics.Canvas;
import android.graphics.Point;
import android.location.Location;
import android.net.Uri;
import android.util.Pair;
import android.view.MotionEvent;

import net.sourceforge.opencamera.cameracontroller.RawImage;
import net.sourceforge.opencamera.preview.BasicApplicationInterface;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.List;

/** Connects the camera engine taken from Open Camera to the OpenBracket screen. */
final class ObCameraInterface extends BasicApplicationInterface {
    private final CameraActivity activity;
    private final ObLocation location;
    private int cameraId;
    private String physicalId;
    private String flash = "flash_off";
    private String focusPhoto = "focus_mode_continuous_picture", focusVideo = "focus_mode_continuous_video";
    private int zoom = -1;

    ObCameraInterface(CameraActivity activity, ObLocation location) {
        this.activity = activity;
        this.location = location;
        loadCamera();
        flash = ObPrefs.sp(activity).getString(ObPrefs.FLASH, "flash_off");
    }

    void loadCamera() {
        String key = ObPrefs.camera(activity);
        int colon = key.indexOf(':');
        try {
            cameraId = Integer.parseInt(key.substring(0, colon));
        }
        catch(RuntimeException e) {
            cameraId = 0;
        }
        physicalId = colon >= 0 && colon+1 < key.length() ? key.substring(colon+1) : null;
    }

    private boolean isHdr() {
        return ObPrefs.MODE_HDR.equals(ObPrefs.mode(activity));
    }

    @Override public CameraActivity getContext() { return activity; }
    @Override public boolean useCamera2() { return true; }
    @Override public Location getLocation() { return location.get(); }
    @Override public int getCameraIdPref() { return cameraId; }
    @Override public String getCameraIdSPhysicalPref() { return physicalId; }
    @Override public String getFlashPref() { return flash; }
    @Override public String getFocusPref(boolean is_video) { return is_video ? focusVideo : focusPhoto; }
    @Override public boolean isVideoPref() { return ObPrefs.MODE_VIDEO.equals(ObPrefs.mode(activity)); }
    @Override public int getImageQualityPref() { return ObPrefs.quality(activity); }
    @Override public boolean getShowToastsPref() { return false; }
    @Override public boolean getShutterSoundPref() { return ObPrefs.shutterSound(activity); }
    @Override public boolean getGeotaggingPref() { return ObPrefs.location(activity); }
    @Override public int getZoomPref() { return zoom; }
    private boolean isNight() {
        return ObPrefs.MODE_NIGHT.equals(ObPrefs.mode(activity));
    }

    @Override public boolean isExpoBracketingPref() { return isHdr() || isNight(); }
    @Override public boolean getExpoBracketingDoublePref() { return isHdr() && ObPrefs.doubleShot(activity); }
    @Override public RawPref getRawPref() {
        if( isNight() ) // RAW per frame, held until the series ends, so at most NIGHT_RAW_MAX frames
            return ObPrefs.nightRaw(activity) && ObPrefs.nightFrames(activity) <= ObPrefs.NIGHT_RAW_MAX ? RawPref.RAWPREF_JPEG_DNG : RawPref.RAWPREF_JPEG_ONLY;
        return ObPrefs.raw(activity) && !isVideoPref() ? RawPref.RAWPREF_JPEG_DNG : RawPref.RAWPREF_JPEG_ONLY;
    }
    @Override public int getMaxRawImages() { return isNight() ? Math.max(14, Math.min(ObPrefs.NIGHT_RAW_MAX, ObPrefs.nightFrames(activity))) : 14; }
    /** Night frames go one after the other, so the viewfinder keeps running and each frame can wait for a steady phone. */
    @Override public boolean useCamera2FastBurst() { return !isNight(); }
    @Override public int getExpoBracketingNImagesPref() { return isNight() ? ObPrefs.nightFrames(activity) : Math.max(3, ObPrefs.series(activity)); }
    @Override public double getExpoBracketingStopsPref() { return getExpoBracketingNImagesPref()-1.0; } // 2 stops between frames, also when zones are off
    @Override public boolean needsStoragePermission() { return false; }
    @Override public void requestStoragePermission() { }
    @Override public void requestCameraPermission() { activity.askCameraPermission(); }
    @Override public void requestRecordAudioPermission() { activity.askAudioPermission(); }
    @Override public int getDisplayRotation(boolean prefer_later) { return activity.getWindowManager().getDefaultDisplay().getRotation(); }

    @Override public void getDisplaySize(Point size, boolean exclude_insets) {
        activity.getWindowManager().getDefaultDisplay().getRealSize(size);
    }

    /** Without a choice: the largest size up to 22 MP, so a binned 12.5 MP sensor stays at 12.5 MP. */
    @Override public Pair<Integer,Integer> getCameraResolutionPref(CameraResolutionConstraints constraints) {
        String saved = ObPrefs.cameraResolution(activity, ObPrefs.camera(activity));
        if( saved != null ) {
            String[] p = saved.split(" ");
            if( p.length == 2 ) {
                try {
                    return new Pair<>(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                }
                catch(NumberFormatException ignored) { }
            }
        }
        constraints.has_max_mp = true;
        constraints.max_mp = (int)CameraList.AUTO_MAX_PIXELS;
        return null;
    }

    @Override public void setCameraIdPref(int id, String physical) {
        cameraId = id;
        physicalId = physical;
        ObPrefs.setCamera(activity, id + ":" + (physical == null ? "" : physical));
    }
    @Override public void setFlashPref(String value) {
        flash = value;
        ObPrefs.sp(activity).edit().putString(ObPrefs.FLASH, value).apply();
    }
    @Override public void setFocusPref(String value, boolean is_video) {
        if( is_video )
            focusVideo = value;
        else
            focusPhoto = value;
    }
    @Override public void setVideoPref(boolean is_video) { }
    @Override public void setCameraResolutionPref(int width, int height) { }
    @Override public void setVideoQualityPref(String q) { }
    @Override public void setZoomPref(int z) { zoom = z; }
    @Override public void setSceneModePref(String v) { }
    @Override public void clearSceneModePref() { }
    @Override public void setColorEffectPref(String v) { }
    @Override public void clearColorEffectPref() { }
    @Override public void setWhiteBalancePref(String v) { }
    @Override public void clearWhiteBalancePref() { }
    @Override public void setWhiteBalanceTemperaturePref(int v) { }
    @Override public void setISOPref(String v) { }
    @Override public void clearISOPref() { }
    @Override public void setExposureCompensationPref(int v) { }
    @Override public void clearExposureCompensationPref() { }
    @Override public void setExposureTimePref(long v) { }
    @Override public void clearExposureTimePref() { }
    @Override public void setFocusDistancePref(float v, boolean t) { }

    @Override public void cameraSetup() { activity.onCameraReady(); }
    @Override public void touchEvent(MotionEvent e) { }
    @Override public void onDrawPreview(Canvas c) { }
    @Override public void onContinuousFocusMove(boolean start) {
        if( activity.focus != null )
            activity.focus.continuousMove(start);
    }
    @Override public void onPhotoError() { activity.onCaptureFailed(); }
    @Override public void onCameraError() { activity.onCaptureFailed(); }
    @Override public void onFailedStartPreview() { activity.onCaptureFailed(); }
    @Override public void onCaptureStarted() { activity.onCaptureStarted(); }
    @Override public void onPictureCompleted() { activity.onCaptureCompleted(); }
    @Override public void cameraInOperation(boolean in_operation, boolean is_video) { activity.onCameraBusy(in_operation); }

    @Override public boolean onPictureTaken(byte[] data, Date date) {
        activity.onImages(java.util.Collections.singletonList(data), date);
        return true;
    }
    @Override public boolean onBurstPictureTaken(List<byte[]> images, Date date) {
        activity.onImages(images, date);
        return true;
    }
    @Override public boolean onRawPictureTaken(RawImage raw, Date date) {
        activity.onRawImages(java.util.Collections.singletonList(raw));
        return true;
    }
    @Override public boolean onRawBurstPictureTaken(List<RawImage> raws, Date date) {
        activity.onRawImages(raws);
        return true;
    }

    @Override public boolean isFocusBracketingSourceAutoPref() { return false; }
    // simple video mode
    @Override public VideoMethod createOutputVideoMethod() { return VideoMethod.MEDIASTORE; }
    @Override public File createOutputVideoFile(String extension) throws IOException { throw new IOException("not used"); }
    @Override public Uri createOutputVideoSAF(String extension) throws IOException { throw new IOException("not used"); }
    @Override public Uri createOutputVideoUri() { return null; }
    @Override public Uri createOutputVideoMediaStore(String extension) throws IOException {
        String name = "VID_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT).format(new Date()) + "." + extension;
        return CaptureStore.create(activity, CaptureStore.videos(activity), ObPrefs.relativeMain(activity), name, "video/" + extension);
    }
    @Override public void startedVideo() { activity.onVideoState(true); }
    @Override public void stoppedVideo(VideoMethod m, Uri uri, String filename) {
        if( uri != null )
            CaptureStore.publish(activity, uri);
        activity.onVideoState(false);
    }
    @Override public void restartedVideo(VideoMethod m, Uri uri, String filename) { stoppedVideo(m, uri, filename); }
    @Override public void deleteUnusedVideo(VideoMethod m, Uri uri, String filename) {
        if( uri != null )
            CaptureStore.delete(activity, uri);
    }
    @Override public void onVideoError(int what, int extra) { activity.onCaptureFailed(); }
    @Override public void onVideoRecordStartError(net.sourceforge.opencamera.preview.VideoProfile p) { activity.onCaptureFailed(); }
    @Override public void onVideoRecordStopError(net.sourceforge.opencamera.preview.VideoProfile p) { activity.onCaptureFailed(); }
    @Override public void onFailedCreateVideoFileError() { activity.onCaptureFailed(); }
}
