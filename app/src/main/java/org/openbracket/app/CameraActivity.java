/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.R;
import net.sourceforge.opencamera.cameracontroller.CameraController;
import net.sourceforge.opencamera.cameracontroller.RawImage;
import net.sourceforge.opencamera.preview.Preview;
import org.openbracket.core.FileNamer;
import org.openbracket.core.NightTracker;
import org.openbracket.core.PhotoItem;
import org.openbracket.core.ZoneFinder;
import org.openbracket.core.ZoneMeter;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Camera screen of the design mockup: header above, controls on a transparent strip below. */
public final class CameraActivity extends Activity implements ZoneOverlay.Listener {
    private static final int REQ_CAMERA = 1, REQ_LOCATION = 2, REQ_AUDIO = 3;
    private static final long METER_MS = 600;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Uri> jpegs = new ArrayList<>(), allFiles = new ArrayList<>();
    private Preview preview;
    private ObCameraInterface bridge;
    private ObLocation location;
    private ZoneOverlay zones;
    FocusOverlay focus;
    private LinearLayout header, lensRow, modeRow, autoRow;
    private ImageView thumb;
    private View shutter, shutterDot;
    private ProgressBar busy;
    private List<CameraList.Entry> cameras = new ArrayList<>();
    private volatile String seriesBase;
    private volatile boolean paused;
    private boolean capturing, recording;

    // night mode
    private NightOverlay night;
    /** Idle analysis about 30 % slower than before, so the points stay calm; faster while shooting. */
    private static final long NIGHT_MS = 200, NIGHT_ACTIVE_MS = 60, NIGHT_TIMEOUT_MS = 6000, PHASE1_STEP_MS = 800, FRAME_WAIT_MS = 2000;
    private static final int NIGHT_W = 192;
    private static final long HDR_MAX_EXPOSURE_MS = 250;
    private static final int PHASE_IDLE = 0, PHASE_CHECK = 1, PHASE_SHOOT = 2;
    private int[] nightRef, nightPoints = new int[0];
    private float nightGain = 1f, smoothX, smoothY, dotSmoothX, dotSmoothY;
    private float[] pointSmooth;
    private int[] pointsOf;
    private volatile int lastCommonN;
    private int nightH;
    private long steadySince = -1, stillSince = -1, nightPressed = -1, lastPick;
    private volatile float gyro;
    private boolean nightSteady, nightStill;
    private int phase = PHASE_IDLE;
    private long phaseStart;
    private final List<int[]> checkLumas = new ArrayList<>();
    private int checkStep;
    private int[] lastLuma;
    /** Read by the camera thread before every further frame. */
    private volatile boolean gateOpen;
    private volatile double lastMoved;
    private float prevCommonX, prevCommonY, stepSmooth;
    private volatile float lastCommonX, lastCommonY;
    private boolean havePrev;
    private volatile boolean pointsSeen;
    private long calmSince = -1;
    private float nightLight;
    /** Shift of each night frame against the reference in preview pixels, x and y, NaN if unknown. */
    private final List<float[]> frameShift = java.util.Collections.synchronizedList(new ArrayList<>());
    private volatile long frameWaitSince;
    private volatile int framesTaken;
    private final List<Float> frameMotion = java.util.Collections.synchronizedList(new ArrayList<>());
    private int nightTotal;
    private double[] nightEvs;
    private android.hardware.SensorManager sensors;
    private final android.hardware.SensorEventListener gyroListener = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            float m = (float)Math.sqrt(e.values[0]*e.values[0]+e.values[1]*e.values[1]+e.values[2]*e.values[2]);
            gyro = Math.max(m, gyro*0.8f); // keeps short jolts for a moment
        }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    private boolean nightMode() {
        return ObPrefs.MODE_NIGHT.equals(ObPrefs.mode(this));
    }

    private final Runnable nightLoop = new Runnable() {
        @Override public void run() {
            if( paused || !nightMode() )
                return;
            trackNight();
            brighten();
            main.postDelayed(this, phase == PHASE_IDLE ? NIGHT_MS : NIGHT_ACTIVE_MS);
        }
    };

    // brighter viewfinder in the dark: average of the last viewfinder pictures, lifted (0.5.3)
    private static final int BRIGHT_W = 480;
    private android.widget.ImageView brightView;
    private final org.openbracket.core.NightView brightener = new org.openbracket.core.NightView();
    private boolean brightOn;
    private Bitmap brightBitmap;
    private long lastBright;

    private void brighten() {
        View v = preview.getView();
        int[] luma = lastLuma;
        if( !(v instanceof TextureView) || !((TextureView)v).isAvailable() || v.getWidth() == 0 || luma == null ) {
            hideBright();
            return;
        }
        int median = org.openbracket.core.NightView.median(luma);
        if( !brightOn && median > org.openbracket.core.NightView.SHOW_BELOW || brightOn && median > org.openbracket.core.NightView.HIDE_ABOVE ) {
            hideBright();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if( brightOn && now - lastBright < NIGHT_MS ) // the point tracking runs faster, the picture need not
            return;
        lastBright = now;
        int h = Math.max(1, BRIGHT_W*v.getHeight()/v.getWidth());
        Bitmap b = ((TextureView)v).getBitmap(BRIGHT_W, h);
        if( b == null )
            return;
        int[] px = new int[BRIGHT_W*h];
        b.getPixels(px, 0, BRIGHT_W, 0, 0, BRIGHT_W, h);
        b.recycle();
        int[] out = brightener.update(px, BRIGHT_W, h);
        if( brightBitmap == null || brightBitmap.getWidth() != BRIGHT_W || brightBitmap.getHeight() != h )
            brightBitmap = Bitmap.createBitmap(BRIGHT_W, h, Bitmap.Config.ARGB_8888);
        brightBitmap.setPixels(out, 0, BRIGHT_W, 0, 0, BRIGHT_W, h);
        // exactly over the viewfinder, which may be smaller than the screen
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)brightView.getLayoutParams();
        if( lp.width != v.getWidth() || lp.height != v.getHeight() ) {
            lp.width = v.getWidth();
            lp.height = v.getHeight();
            brightView.setLayoutParams(lp);
        }
        int[] at = new int[2], base = new int[2];
        v.getLocationInWindow(at);
        ((View)brightView.getParent()).getLocationInWindow(base);
        brightView.setX(at[0]-base[0]);
        brightView.setY(at[1]-base[1]);
        brightView.setImageBitmap(brightBitmap);
        brightView.invalidate();
        if( !brightOn ) {
            brightOn = true;
            brightView.setVisibility(View.VISIBLE);
        }
    }

    private void hideBright() {
        if( brightOn || brightView.getVisibility() != View.GONE ) {
            brightOn = false;
            brightView.setVisibility(View.GONE);
            brightener.reset();
        }
    }

    private int[] previewLuma(View v, int h) {
        Bitmap b = ((TextureView)v).getBitmap(NIGHT_W, h);
        if( b == null )
            return null;
        int[] px = new int[NIGHT_W*h];
        b.getPixels(px, 0, NIGHT_W, 0, 0, NIGHT_W, h);
        b.recycle();
        for(int i=0;i<px.length;i++) {
            int c = px[i];
            px[i] = (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
        }
        return px;
    }

    /**
     * Follows the control points in the viewfinder. Before the shutter the points stay as long as
     * they can be found and only lost ones are replaced, so they no longer jump around. After the
     * shutter the reference is fixed: phase 1 tries the darkest, the brightest and the middle
     * exposure and keeps the points seen in all three; in phase 2 every frame waits until the
     * points are green again, and the preview keeps running between the frames.
     */
    private void trackNight() {
        View v = preview.getView();
        if( !(v instanceof TextureView) || !((TextureView)v).isAvailable() || v.getWidth() == 0 )
            return;
        int h = Math.max(1, NIGHT_W*v.getHeight()/v.getWidth());
        int[] px = previewLuma(v, h);
        if( px == null )
            return;
        lastLuma = px;
        long now = SystemClock.uptimeMillis();
        if( nightRef == null || nightH != h ) {
            setReference(px);
            nightH = h;
            nightPoints = NightTracker.pickStable(px, NIGHT_W, h, new int[0], NightTracker.MAX_POINTS);
            lastPick = now;
        }
        int n = nightPoints.length/2;
        float[] cost = new float[n];
        // reference and current picture stretched with the same gain, so dark contours count
        int[] refS = NightTracker.stretch(nightRef, nightGain), curS = NightTracker.stretch(px, nightGain);
        int[] offsets = n == 0 ? new int[0] : NightTracker.trackNormalized(refS, curS, NIGHT_W, h, nightPoints, phase == PHASE_IDLE ? 6 : 10, cost);
        boolean[] outlier = new boolean[n];
        float[] common = NightTracker.commonShift(offsets, cost, outlier);
        double raw;
        // stillness: how far the picture moved since the last analysis, from the points alone.
        // Night frames are released on this, not on returning to the starting position.
        if( common[2] >= 1 ) {
            float sx = common[0]-prevCommonX, sy = common[1]-prevCommonY;
            stepSmooth = havePrev ? 0.5f*stepSmooth + 0.5f*(float)Math.hypot(sx, sy) : 0f;
            prevCommonX = common[0];
            prevCommonY = common[1];
            havePrev = true;
            lastCommonX = common[0];
            lastCommonN = (int)common[2];
            lastCommonY = common[1];
            pointsSeen = true;
        }
        else {
            havePrev = false;
            pointsSeen = false;
        }
        if( common[2] >= 1 ) {
            // smoothed over a few analyses: a single noisy frame no longer makes the circles jump;
            // while shooting it follows faster, so a hit is seen at once
            float k = phase == PHASE_SHOOT ? 0.65f : 0.45f;
            smoothX = (1f-k)*smoothX + k*common[0];
            smoothY = (1f-k)*smoothY + k*common[1];
            raw = Math.hypot(common[0], common[1]);
        }
        else {
            smoothX *= 0.5f;
            smoothY *= 0.5f;
            raw = 0;
        }
        // only the image points count; the gyroscope plays no part in the movement any more
        double moved = common[2] >= 1 ? Math.hypot(smoothX, smoothY) : raw;
        lastMoved = moved;
        boolean steadyNow = moved < 0.75, stillNow = moved < 0.3 && pointsSeen;
        steadySince = steadyNow ? (steadySince < 0 ? now : steadySince) : -1;
        stillSince = stillNow ? (stillSince < 0 ? now : stillSince) : -1;
        nightSteady = steadySince >= 0 && now-steadySince > 300;
        nightStill = stillSince >= 0 && now-stillSince > 1500;

        int globalLevel = NightTracker.level(moved);
        int[] levels = new int[n];
        float scale = v.getWidth()/(float)NIGHT_W;
        int[] loc = new int[2], over = new int[2];
        v.getLocationOnScreen(loc);
        night.getLocationOnScreen(over);
        float ox = loc[0]-over[0], oy = loc[1]-over[1];
        // Each point keeps its own movement, smoothed: the ring stays on the stored spot, the arrow
        // points to where that spot is now. Turning the phone shows as different arrows (0.5.3).
        if( pointSmooth == null || pointSmooth.length != nightPoints.length || pointsOf != nightPoints ) {
            pointSmooth = new float[nightPoints.length];
            pointsOf = nightPoints;
        }
        float[] ref = new float[nightPoints.length], cur = new float[nightPoints.length];
        float[] dist = new float[n];
        int inliers = 0;
        for(int i=0;i<n;i++) {
            if( !outlier[i] && i*2+1 < offsets.length ) {
                pointSmooth[i*2] = 0.6f*pointSmooth[i*2] + 0.4f*offsets[i*2];
                pointSmooth[i*2+1] = 0.6f*pointSmooth[i*2+1] + 0.4f*offsets[i*2+1];
                dist[inliers++] = (float)Math.hypot(pointSmooth[i*2], pointSmooth[i*2+1]);
            }
            ref[i*2] = ox+nightPoints[i*2]*scale;
            ref[i*2+1] = oy+nightPoints[i*2+1]*scale;
            cur[i*2] = ref[i*2] + (outlier[i] ? 0 : pointSmooth[i*2]*scale);
            cur[i*2+1] = ref[i*2+1] + (outlier[i] ? 0 : pointSmooth[i*2+1]*scale);
        }
        // the shift that counts: three quarters of the points must be this close (turning included)
        float spread = 0f;
        if( inliers > 0 ) {
            float[] d = java.util.Arrays.copyOf(dist, inliers);
            java.util.Arrays.sort(d);
            spread = d[Math.min(inliers-1, (int)Math.ceil(inliers*0.75)-1)];
        }
        // centre dot: calmer than the points, in units of the green tolerance
        dotSmoothX = 0.7f*dotSmoothX + 0.3f*smoothX;
        dotSmoothY = 0.7f*dotSmoothY + 0.3f*smoothY;
        float tolerance = phase == PHASE_SHOOT ? NightTracker.SHOOT_GREEN : 0.75f;
        float dotX = dotSmoothX/tolerance, dotY = dotSmoothY/tolerance;
        int level = NightTracker.level(moved);
        for(int i=0;i<n;i++) {
            float own = (float)Math.hypot(pointSmooth[i*2], pointSmooth[i*2+1]);
            levels[i] = outlier[i] ? 3 : phase == PHASE_SHOOT ? NightTracker.shootLevel(own) : NightTracker.level(own);
        }
        if( phase == PHASE_SHOOT ) {
            // while shooting the start points are the target, with a wider tolerance: the stored
            // shift of each frame lets the merger correct what remains. The picture must also be
            // still at that moment, otherwise the frame would be blurred.
            level = !pointsSeen ? 0 : Math.max(NightTracker.shootLevel(inliers > 0 ? spread : moved), NightTracker.stillLevel(stepSmooth));
        }
        String status, bar = null;
        float progress = -1f;
        if( phase == PHASE_CHECK ) {
            long t = now-phaseStart;
            progress = Math.min(1f, t/(3f*PHASE1_STEP_MS))*0.2f;
            bar = getString(R.string.ob_night_phase1, Math.max(1, (int)Math.ceil((3*PHASE1_STEP_MS-t)/1000.0)));
            status = getString(R.string.ob_night_hold);
            stepCheck(t, px);
        }
        else if( phase == PHASE_SHOOT ) {
            int done = Math.min(framesTaken, nightTotal);
            progress = 0.2f + 0.8f*done/Math.max(1, nightTotal);
            double ev = nightEvs != null && done < nightEvs.length ? nightEvs[done] : 0;
            bar = getString(R.string.ob_night_phase2, Math.min(done+1, nightTotal), nightTotal, String.format(Locale.GERMANY, "%+.0f", ev));
            status = getString(level == 0 ? R.string.ob_night_hold : level == 1 ? R.string.ob_night_slight : R.string.ob_night_wait_still);
            // the camera thread asks before each frame. Only the image points decide: back at the
            // start points and still for 120 ms opens it. Without points it opens after a short wait.
            long waited = frameWaitSince > 0 ? now-frameWaitSince : 0;
            boolean calm = pointsSeen && level == 0;
            calmSince = calm ? (calmSince < 0 ? now : calmSince) : -1;
            gateOpen = (calm && now-calmSince >= 120) || (!pointsSeen && waited > 800) || waited > FRAME_WAIT_MS;
        }
        else if( nightPressed >= 0 )
            status = getString(R.string.ob_night_waiting);
        else if( nightPoints.length == 0 )
            status = getString(R.string.ob_night_too_dark);
        else
            status = getString(nightStill ? R.string.ob_night_tripod : nightSteady ? R.string.ob_night_steady : R.string.ob_night_moving);
        int colour = level == 0 ? 0xFF4CD48A : level == 1 ? 0xFFE5C33A : 0xFFE5484D;
        night.show(ref, cur, levels, status, colour, phase != PHASE_IDLE, dotX, dotY, level, progress, bar);
        if( phase == PHASE_IDLE )
            refreshPoints(px, h, offsets, outlier, moved, now);
        if( nightPressed >= 0 && !capturing && phase == PHASE_IDLE && (nightSteady || now-nightPressed > NIGHT_TIMEOUT_MS) ) {
            nightPressed = -1;
            busy.setVisibility(View.GONE);
            startCheck();
        }
    }

    /**
     * Before the shutter: when the phone has clearly moved, the current picture becomes the new
     * reference and the reliable points move along; doubtful points are replaced at most every
     * 600 ms, missing ones every 2 s. Runs after drawing, so a frame never mixes old and new points.
     */
    private void refreshPoints(int[] px, int h, int[] offsets, boolean[] outlier, double moved, long now) {
        int n = outlier.length;
        int bad = 0;
        for(boolean b : outlier)
            bad += b ? 1 : 0;
        if( moved >= 2.0 ) {
            // clear movement: the current picture becomes the reference, reliable points move along
            List<Integer> keep = new ArrayList<>();
            for(int i=0;i<n;i++)
                if( !outlier[i] ) {
                    keep.add(nightPoints[i*2]+offsets[i*2]);
                    keep.add(nightPoints[i*2+1]+offsets[i*2+1]);
                }
            setReference(px);
            nightPoints = toArray(keep);
            if( now-lastPick > 600 ) {
                nightPoints = NightTracker.pickStable(px, NIGHT_W, h, nightPoints, NightTracker.MAX_POINTS);
                lastPick = now;
            }
        }
        else if( (bad > 0 && now-lastPick > 600) || (n < NightTracker.MAX_POINTS && now-lastPick > 2000) ) {
            // doubtful points are dropped and replaced; the reference stays, so nothing jumps
            List<Integer> keep = new ArrayList<>();
            for(int i=0;i<n;i++)
                if( !outlier[i] ) {
                    keep.add(nightPoints[i*2]);
                    keep.add(nightPoints[i*2+1]);
                }
            nightPoints = NightTracker.pickStable(nightRef, NIGHT_W, h, toArray(keep), NightTracker.MAX_POINTS);
            lastPick = now;
        }
    }

    private static int[] toArray(List<Integer> l) {
        int[] r = new int[l.size()];
        for(int i=0;i<r.length;i++)
            r[i] = l.get(i);
        return r;
    }

    /** New reference picture; the movement shown starts again from zero. */
    private void setReference(int[] px) {
        nightRef = px;
        nightGain = NightTracker.stretchGain(px);
        smoothX = 0f;
        smoothY = 0f;
        dotSmoothX = 0f;
        dotSmoothY = 0f;
        pointSmooth = null;
    }

    /** Phase 1: the reference stays fixed, then dark, bright and middle exposure in turn. */
    private void startCheck() {
        if( lastLuma == null ) {
            startNight();
            return;
        }
        phase = PHASE_CHECK;
        phaseStart = SystemClock.uptimeMillis();
        setReference(lastLuma);
        if( nightPoints.length == 0 )
            nightPoints = NightTracker.pickStable(nightRef, NIGHT_W, nightH, new int[0], NightTracker.MAX_POINTS);
        checkLumas.clear();
        checkStep = 0;
        setPreviewEv(-1);
        shutter.setEnabled(true);
    }

    /** Preview exposure for phase 1: -1 dark, 0 metered, 1 bright, about two stops each. */
    private void setPreviewEv(int which) {
        if( !preview.supportsExposures() )
            return;
        int min = preview.getMinimumExposure(), max = preview.getMaximumExposure();
        preview.setExposure(which < 0 ? Math.max(min, min/2) : which > 0 ? Math.min(max, max/2) : 0);
    }

    private void stepCheck(long t, int[] px) {
        int want = (int)(t/PHASE1_STEP_MS);
        if( want <= checkStep )
            return;
        checkLumas.add(px); // the last preview of the step, settled at that exposure
        checkStep = want;
        if( checkStep == 1 )
            setPreviewEv(1);
        else if( checkStep == 2 )
            setPreviewEv(0);
        else {
            int[] kept = NightTracker.survivors(checkLumas, NIGHT_W, nightH, nightPoints);
            if( kept.length > 0 )
                nightPoints = kept;
            setReference(px);
            startNight();
        }
    }

    private void startNight() {
        CameraController c = preview.getCameraController();
        if( c == null || capturing ) {
            phase = PHASE_IDLE;
            return;
        }
        // how much light there is, from the metered ISO and exposure time
        nightLight = c.captureResultHasIso() && c.captureResultHasExposureTime() ? c.captureResultIso()*(c.captureResultExposureTime()/1e9f) : 0f;
        if( nightLight > 0f && nightLight < NightLog.BRIGHT )
            Toast.makeText(this, R.string.ob_night_bright, Toast.LENGTH_LONG).show();
        int[] shape = ObPrefs.nightShape(this);
        nightEvs = NightTracker.stageEvs(shape[0], shape[1]);
        nightTotal = nightEvs.length;
        planRaw(c, nightEvs, ObPrefs.nightRawMode(this));
        framesTaken = 0; // every frame, the first too, passes the gate
        frameMotion.clear();
        frameShift.clear();
        calmSince = -1;
        frameWaitSince = SystemClock.uptimeMillis();
        gateOpen = false;
        phase = PHASE_SHOOT;
        c.setExpoBracketingNImages(nightTotal);
        c.setExpoBracketingStops(2.0);
        c.setExpoBracketingEvs(nightEvs);
        c.setNightMaxExposure((nightStill ? ObPrefs.nightStillMs(this) : ObPrefs.nightHandMs(this))*1000000L);
        c.setSlowBurstGate(() -> {
            if( !gateOpen )
                return false;
            frameMotion.add(pointsSeen ? stepSmooth : Float.NaN);
            // only a shift measured on at least two points is trusted later by the merger
            frameShift.add(pointsSeen && lastCommonN >= 2 ? new float[]{lastCommonX, lastCommonY} : new float[]{Float.NaN, Float.NaN});
            framesTaken++;
            gateOpen = false;
            frameWaitSince = SystemClock.uptimeMillis();
            return true;
        });
        preview.takePicturePressed(false, false);
    }

    /** The night series ended or failed: back to the normal viewfinder. */
    private void endNight() {
        CameraController c = preview.getCameraController();
        if( c != null )
            c.setSlowBurstGate(null);
        if( phase != PHASE_IDLE && seriesBase != null && FileNamer.isNight(seriesBase) ) {
            float[] m = new float[frameMotion.size()];
            for(int i=0;i<m.length;i++)
                m[i] = frameMotion.get(i);
            float[] sh = new float[frameShift.size()*2];
            for(int i=0;i<frameShift.size();i++) {
                sh[i*2] = frameShift.get(i)[0];
                sh[i*2+1] = frameShift.get(i)[1];
            }
            NightLog.put(this, seriesBase, m, sh, NIGHT_W, nightLight);
        }
        phase = PHASE_IDLE;
        nightRef = null;
        setPreviewEv(0);
    }

    private final Runnable meter = new Runnable() {
        @Override public void run() {
            if( paused )
                return;
            if( zonesActive() ) {
                layoutZones();
                double[] ev = meterZones();
                if( ev != null )
                    zones.setEv(ev);
            }
            main.postDelayed(this, METER_MS);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R )
            getWindow().setDecorFitsSystemWindows(false);
        else
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        location = new ObLocation(this);
        bridge = new ObCameraInterface(this, location);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        FrameLayout holder = new FrameLayout(this);
        root.addView(holder, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        zones = new ZoneOverlay(this, this);
        root.addView(zones, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        focus = new FocusOverlay(this);
        root.addView(focus, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        brightView = new android.widget.ImageView(this);
        brightView.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        brightView.setVisibility(View.GONE);
        root.addView(brightView, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        night = new NightOverlay(this);
        night.setVisibility(View.GONE);
        root.addView(night, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        sensors = (android.hardware.SensorManager)getSystemService(SENSOR_SERVICE);

        header = Ui.row(this);
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        root.addView(header, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        LinearLayout bottom = Ui.column(this);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));
        autoRow = Ui.row(this);
        autoRow.setGravity(Gravity.CENTER);
        bottom.addView(autoRow, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        HorizontalScrollView lensScroll = new HorizontalScrollView(this);
        lensScroll.setHorizontalScrollBarEnabled(false);
        lensRow = Ui.row(this);
        lensScroll.addView(lensRow);
        bottom.addView(lensScroll, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        modeRow = Ui.row(this);
        modeRow.setGravity(Gravity.CENTER);
        bottom.addView(modeRow, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 0, 2, 0, 2));
        LinearLayout shutterRow = Ui.row(this);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(rounded(0x66000000, 0x66FFFFFF, 8));
        thumb.setClipToOutline(true);
        thumb.setContentDescription(getString(R.string.ob_gallery));
        thumb.setOnClickListener(v -> startActivity(new Intent(this, GalleryActivity.class)));
        shutterRow.addView(thumb, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        FrameLayout shutterBox = new FrameLayout(this);
        shutter = new View(this);
        shutter.setBackground(ring());
        shutter.setContentDescription(getString(R.string.ob_shutter));
        shutter.setOnClickListener(v -> pressShutter());
        shutterBox.addView(shutter, new FrameLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68), Gravity.CENTER));
        shutterDot = new View(this);
        shutterDot.setBackground(dot(Ui.ACCENT));
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52), Gravity.CENTER);
        shutterBox.addView(shutterDot, dotParams);
        shutterDot.setClickable(false);
        busy = new ProgressBar(this);
        busy.setVisibility(View.GONE);
        shutterBox.addView(busy, new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44), Gravity.CENTER));
        shutterRow.addView(shutterBox, Ui.margins(this, 0, Ui.dp(this, 72), 1, 0, 0, 0, 0));
        Button flip = roundButton("↻", v -> flipCamera());
        flip.setContentDescription(getString(R.string.ob_flip));
        shutterRow.addView(flip, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        bottom.addView(shutterRow, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        root.addView(bottom, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));

        root.setOnApplyWindowInsetsListener((v, in) -> {
            int top, end;
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = i.top;
                end = i.bottom;
            }
            else {
                top = in.getSystemWindowInsetTop();
                end = in.getSystemWindowInsetBottom();
            }
            header.setPadding(Ui.dp(this, 8), top+Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
            bottom.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), end+Ui.dp(this, 8));
            // the picture starts below the header, as in the mockup
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams)holder.getLayoutParams();
            p.topMargin = top+Ui.dp(this, 48);
            holder.setLayoutParams(p);
            return in;
        });
        setContentView(root);
        preview = new Preview(bridge, holder);
        focus.attach(preview);
    }

    private GradientDrawable rounded(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(Ui.dp(this, radius));
        g.setStroke(Ui.dp(this, 1), stroke);
        return g;
    }

    private GradientDrawable ring() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.TRANSPARENT);
        g.setStroke(Ui.dp(this, 4), 0xFFF2F3F4);
        return g;
    }

    private GradientDrawable dot(int colour) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colour);
        return g;
    }

    private Button roundButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Ui.TEXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        GradientDrawable g = dot(0x66000000);
        g.setStroke(Ui.dp(this, 1), 0x66FFFFFF);
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    /** Small chip that stays readable on top of the picture. */
    private Button glassChip(CharSequence text, boolean on, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTextColor(on ? Ui.ACCENT_TEXT : Ui.TEXT);
        b.setMinHeight(Ui.dp(this, 36));
        b.setMinimumHeight(Ui.dp(this, 36));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        b.setStateListAnimator(null);
        b.setBackground(rounded(on ? 0x99301F0A : 0x66000000, on ? Ui.ACCENT : 0x55FFFFFF, 18));
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 40));
        p.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        return p;
    }

    private void rebuildHeader() {
        header.removeAllViews();
        Button settings = roundButton("⚙", v -> startActivity(new Intent(this, SettingsActivity.class)));
        settings.setContentDescription(getString(R.string.ob_settings));
        header.addView(settings, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        boolean video = ObPrefs.MODE_VIDEO.equals(ObPrefs.mode(this));
        if( ObPrefs.MODE_HDR.equals(ObPrefs.mode(this)) ) {
            header.addView(glassChip(MergeOptionsUi.seriesLabel(this, ObPrefs.series(this), ObPrefs.doubleShot(this)), ObPrefs.doubleShot(this) || ObPrefs.series(this) != 3,
                    v -> MergeOptionsUi.chooseSeries(this, () -> { rebuildHeader(); reopen(); })), gap());
        }
        else if( nightMode() ) {
            header.addView(glassChip(ObPrefs.nightShape(this)[0] + "×" + ObPrefs.nightShape(this)[1], true, v -> startActivity(new Intent(this, SettingsActivity.class))), gap());
        }
        if( !video ) {
            header.addView(glassChip(ObPrefs.raw(this) ? "RAW+JPEG" : "JPEG", ObPrefs.raw(this), v -> {
                ObPrefs.setFlag(this, ObPrefs.RAW, !ObPrefs.raw(this));
                reopen();
            }), gap());
        }
        List<String> flashes = preview.getSupportedFlashValues();
        if( flashes != null && flashes.size() > 1 ) {
            String f = preview.getCurrentFlashValue();
            header.addView(glassChip(flashLabel(f), f != null && !"flash_off".equals(f), v -> {
                preview.cycleFlash(true, true);
                rebuildHeader();
            }), gap());
        }
        boolean locationOn = ObPrefs.location(this);
        Button loc = glassChip(getString(locationOn ? R.string.ob_location_on : R.string.ob_location_off), locationOn, v -> toggleLocation());
        header.addView(loc, gap());
    }

    private String flashLabel(String f) {
        if( f != null && f.endsWith("auto") )
            return getString(R.string.ob_flash_auto);
        if( f != null && f.endsWith("_on") )
            return getString(R.string.ob_flash_on);
        return getString(R.string.ob_flash_off);
    }

    private void toggleLocation() {
        if( ObPrefs.metadataOff(this) ) {
            Toast.makeText(this, R.string.ob_location_blocked, Toast.LENGTH_LONG).show();
            return;
        }
        boolean on = !ObPrefs.flag(this, ObPrefs.LOCATION, false);
        ObPrefs.setFlag(this, ObPrefs.LOCATION, on);
        if( on && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            return;
        }
        applyLocation();
    }

    private void applyLocation() {
        if( ObPrefs.location(this) )
            location.start();
        else
            location.stop();
        rebuildHeader();
    }

    private void rebuildModes() {
        modeRow.removeAllViews();
        String[][] modes = {{ObPrefs.MODE_PHOTO, getString(R.string.ob_mode_photo)}, {ObPrefs.MODE_HDR, "HDR"}, {ObPrefs.MODE_NIGHT, getString(R.string.ob_mode_night)}, {ObPrefs.MODE_VIDEO, getString(R.string.ob_mode_video)}};
        String current = ObPrefs.mode(this);
        for(String[] m : modes) {
            if( (ObPrefs.MODE_HDR.equals(m[0]) || ObPrefs.MODE_NIGHT.equals(m[0])) && !preview.supportsExpoBracketing() )
                continue;
            boolean on = m[0].equals(current);
            TextView t = Ui.text(this, m[1], 14, on ? Ui.ACCENT_TEXT : Ui.TEXT);
            t.setShadowLayer(4, 0, 1, 0xCC000000);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
            t.setOnClickListener(v -> setMode(m[0]));
            modeRow.addView(t, new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 36)));
        }
    }

    private void rebuildLenses() {
        lensRow.removeAllViews();
        String current = ObPrefs.camera(this);
        CameraList.Entry active = CameraList.find(cameras, current);
        boolean front = active != null && active.front;
        for(CameraList.Entry e : CameraList.byFactor(cameras)) {
            if( e.front != front || !CameraList.shown(this, e) )
                continue;
            String n = ObPrefs.cameraName(this, e.key);
            lensRow.addView(glassChip(n != null ? n : e.zoomLabel, e.key.equals(current), v -> switchCamera(e)), gap());
        }
        String size = sizeText();
        lensRow.addView(glassChip(size, false, v -> startActivity(new Intent(this, CamerasActivity.class))), gap());
    }

    private String sizeText() {
        CameraController c = preview.getCameraController();
        if( c == null )
            return "";
        CameraController.Size s = c.getPictureSize();
        return s == null ? "" : String.format(Locale.GERMANY, "%.1f MP", s.width*(double)s.height/1e6);
    }

    private void setMode(String mode) {
        if( capturing || recording || mode.equals(ObPrefs.mode(this)) )
            return;
        boolean wasVideo = ObPrefs.MODE_VIDEO.equals(ObPrefs.mode(this));
        ObPrefs.setMode(this, mode);
        if( wasVideo != ObPrefs.MODE_VIDEO.equals(mode) )
            preview.switchVideo(false, false); // reopens the camera itself
        else
            reopen();
    }

    private void reopen() {
        if( capturing || recording )
            return;
        preview.reopenCamera();
    }

    private void switchCamera(CameraList.Entry e) {
        if( capturing || recording || e.key.equals(ObPrefs.camera(this)) )
            return;
        ObPrefs.setCamera(this, e.key);
        bridge.loadCamera();
        preview.setCamera(e.index, e.physicalId);
    }

    private void flipCamera() {
        CameraList.Entry active = CameraList.find(cameras, ObPrefs.camera(this));
        if( active == null )
            return;
        for(CameraList.Entry e : cameras) {
            if( e.front != active.front && CameraList.shown(this, e) ) {
                switchCamera(e);
                return;
            }
        }
    }

    /** Called by the engine when the camera is ready. */
    void onCameraReady() {
        rebuildHeader();
        rebuildModes();
        rebuildLenses();
        boolean video = ObPrefs.MODE_VIDEO.equals(ObPrefs.mode(this));
        shutterDot.setBackground(dot(video ? 0xFFE5484D : Ui.ACCENT));
        if( (ObPrefs.MODE_HDR.equals(ObPrefs.mode(this)) || nightMode()) && !preview.supportsExpoBracketing() ) {
            Toast.makeText(this, R.string.ob_no_hdr, Toast.LENGTH_LONG).show();
            ObPrefs.setMode(this, ObPrefs.MODE_PHOTO);
            main.post(this::reopen);
            return;
        }
        zones.setVisibility(zonesActive() ? View.VISIBLE : View.GONE);
        startNightTracking();
        zones.setProposal(null);
        rebuildAutoRow(false);
        main.post(this::layoutZones);
    }

    private boolean zonesActive() {
        return ObPrefs.MODE_HDR.equals(ObPrefs.mode(this)) && ObPrefs.zones(this) && preview.supportsExpoBracketing()
                && preview.getView() instanceof TextureView;
    }

    private void rebuildAutoRow(boolean proposing) {
        autoRow.removeAllViews();
        if( !zonesActive() )
            return;
        if( proposing ) {
            autoRow.addView(glassChip(getString(R.string.ob_zones_accept), true, v -> acceptZones()), gap());
            autoRow.addView(glassChip(getString(R.string.ob_zones_reject), false, v -> {
                zones.setProposal(null);
                rebuildAutoRow(false);
            }), gap());
        }
        else
            autoRow.addView(glassChip(getString(R.string.ob_zones_auto), false, v -> proposeZones()), gap());
    }

    /** Analyses the picture and shows three suggested zones. */
    private void proposeZones() {
        View v = preview.getView();
        if( !(v instanceof TextureView) || !((TextureView)v).isAvailable() || v.getWidth() == 0 )
            return;
        int w = 96, h = Math.max(1, 96*v.getHeight()/v.getWidth());
        Bitmap b = ((TextureView)v).getBitmap(w, h);
        if( b == null )
            return;
        int[] p = new int[w*h];
        b.getPixels(p, 0, w, 0, 0, w, h);
        b.recycle();
        for(int i=0;i<p.length;i++) {
            int c = p[i];
            p[i] = (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
        }
        float[][] found = ZoneFinder.find(p, w, h);
        if( found == null ) {
            Toast.makeText(this, R.string.ob_zones_flat, Toast.LENGTH_LONG).show();
            return;
        }
        zones.setProposal(found);
        rebuildAutoRow(true);
    }

    private void acceptZones() {
        zones.acceptProposal();
        rebuildAutoRow(false);
        onZoneTapped(zones.screenX(ZoneOverlay.MIDTONES), zones.screenY(ZoneOverlay.MIDTONES));
    }

    private void layoutZones() {
        View v = preview.getView();
        int[] a = new int[2], b = new int[2];
        v.getLocationOnScreen(a);
        zones.getLocationOnScreen(b);
        float left = a[0]-b[0], top = a[1]-b[1];
        zones.setFrame(left, top, left+v.getWidth(), top+v.getHeight());
    }

    private double mean(Bitmap b, float fx, float fy) {
        int w = b.getWidth(), h = b.getHeight(), r = Math.max(2, w/12);
        int cx = Math.round(fx*w), cy = Math.round(fy*h);
        double sum = 0;
        int n = 0;
        for(int y=Math.max(0, cy-r);y<Math.min(h, cy+r);y++) {
            for(int x=Math.max(0, cx-r);x<Math.min(w, cx+r);x++) {
                int p = b.getPixel(x, y);
                double l = 0.2126*ZoneMeter.toLinear(((p>>16)&255)/255.0) + 0.7152*ZoneMeter.toLinear(((p>>8)&255)/255.0) + 0.0722*ZoneMeter.toLinear((p&255)/255.0);
                sum += l;
                n++;
            }
        }
        return n == 0 ? 0.18 : sum/n;
    }

    /** Exposure offsets from the live picture, or null when none is available. */
    private double[] meterZones() {
        View v = preview.getView();
        if( !(v instanceof TextureView) || !((TextureView)v).isAvailable() || v.getWidth() == 0 )
            return null;
        Bitmap b = ((TextureView)v).getBitmap(96, Math.max(1, 96*v.getHeight()/v.getWidth()));
        if( b == null )
            return null;
        double[] e = ZoneMeter.exposures(
                mean(b, zones.zoneX(ZoneOverlay.HIGHLIGHTS), zones.zoneY(ZoneOverlay.HIGHLIGHTS)),
                mean(b, zones.zoneX(ZoneOverlay.MIDTONES), zones.zoneY(ZoneOverlay.MIDTONES)),
                mean(b, zones.zoneX(ZoneOverlay.SHADOWS), zones.zoneY(ZoneOverlay.SHADOWS)));
        b.recycle();
        return e;
    }

    @Override public void onZoneMoved() { }

    /** Focus goes to the tapped zone, through the same path as a tap on the viewfinder. */
    @Override public void onZoneTapped(float viewX, float viewY) {
        View v = preview.getView();
        int[] a = new int[2], b = new int[2];
        v.getLocationOnScreen(a);
        zones.getLocationOnScreen(b);
        float x = viewX-(a[0]-b[0]), y = viewY-(a[1]-b[1]);
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(t, t+30, MotionEvent.ACTION_UP, x, y, 0);
        preview.touchEvent(down);
        preview.touchEvent(up);
        down.recycle();
        up.recycle();
    }

    private void pressShutter() {
        if( ObPrefs.MODE_VIDEO.equals(ObPrefs.mode(this)) ) {
            preview.takePicturePressed(false, false);
            return;
        }
        if( phase == PHASE_CHECK ) { // a second press cancels the night check
            endNight();
            return;
        }
        if( capturing || phase != PHASE_IDLE || preview.getCameraController() == null )
            return;
        CameraController c = preview.getCameraController();
        Session.finish(this);
        synchronized(jpegs) {
            jpegs.clear();
            allFiles.clear();
        }
        CameraList.Entry active = CameraList.find(cameras, ObPrefs.camera(this));
        String modeTag = nightMode() ? "NACHT" : ObPrefs.MODE_HDR.equals(ObPrefs.mode(this)) ? "HDR" : "FOTO";
        seriesBase = FileNamer.name(ObPrefs.namePattern(this), new Date(), modeTag, active == null ? null : active.zoomLabel)
                + (nightMode() ? FileNamer.NIGHT : "");
        c.setNightMaxExposure(0);
        c.setBracketMaxExposure(0);
        c.setSlowBurstGate(null);
        c.setNightRawMask(null);
        rawFrames = null;
        seriesFrames = 0;
        if( nightMode() ) {
            if( ObPrefs.nightWait(this) && !nightSteady ) {
                nightPressed = SystemClock.uptimeMillis();
                busy.setVisibility(View.VISIBLE);
            }
            else
                startCheck();
            return;
        }
        if( ObPrefs.MODE_HDR.equals(ObPrefs.mode(this)) ) {
            double[] three = zonesActive() ? meterZones() : null;
            int count = ObPrefs.series(this);
            if( count == 0 )
                count = three != null ? ZoneMeter.autoCount(three) : 3;
            c.setExpoBracketingNImages(count);
            c.setExpoBracketingStops(count-1.0);
            double[] evs = ZoneMeter.series(three != null ? three : ZoneMeter.fallback(), count);
            c.setExpoBracketingEvs(evs);
            planRaw(c, evs, org.openbracket.core.RawPlan.MIX); // with RAW on: at most 3 RAW, darkest, middle, brightest
            // handheld: no single frame longer than 1/4 s, brighter steps take a higher ISO instead.
            // Before, dark scenes gave frames of several seconds: slow and full of double edges.
            c.setBracketMaxExposure(HDR_MAX_EXPOSURE_MS*1000000L);
        }
        preview.takePicturePressed(false, false);
    }

    void onCaptureStarted() {
        capturing = true;
        runOnUiThread(() -> {
            if( phase != PHASE_SHOOT ) // the night overlay shows its own progress
                busy.setVisibility(View.VISIBLE);
            shutter.setEnabled(false);
        });
    }

    void onCameraBusy(boolean inOperation) { }

    void onCaptureFailed() {
        runOnUiThread(() -> {
            if( phase != PHASE_IDLE )
                endNight();
            capturing = false;
            busy.setVisibility(View.GONE);
            shutter.setEnabled(true);
            Toast.makeText(this, R.string.ob_capture_failed, Toast.LENGTH_LONG).show();
        });
    }

    private String relative() {
        return ObPrefs.MODE_PHOTO.equals(ObPrefs.mode(this)) && !ObPrefs.editAfter(this) ? ObPrefs.relativeMain(this) : ObPrefs.relativeOriginals(this);
    }

    /** Frames of the coming series that also give a RAW file, and how many frames it has. */
    private volatile int[] rawFrames;
    private volatile int seriesFrames;

    private void planRaw(CameraController c, double[] evs, String mode) {
        boolean[] mask = org.openbracket.core.RawPlan.mask(evs, mode);
        c.setNightRawMask(mask);
        rawFrames = org.openbracket.core.RawPlan.frames(mask);
        seriesFrames = evs.length;
    }

    private String frameName(int i, int total, String extension) {
        return total == 1 ? seriesBase + "." + extension : seriesBase + "_" + (total > 10 ? String.format(Locale.ROOT, "%02d", i) : String.valueOf(i)) + "." + extension;
    }

    /** Copies of the frames are written in the order they arrive, on one background thread. */
    void onImages(List<byte[]> images, Date date) {
        final List<byte[]> copy = new ArrayList<>(images);
        final String relative = relative();
        worker.execute(() -> {
            try {
                for(int i=0;i<copy.size();i++) {
                    Uri u = CaptureStore.saveJpeg(this, copy.get(i), relative, frameName(i, copy.size(), "jpg"));
                    synchronized(jpegs) {
                        jpegs.add(u);
                        allFiles.add(u);
                    }
                }
            }
            catch(IOException | RuntimeException e) {
                main.post(this::onCaptureFailed);
            }
        });
    }

    void onRawImages(List<RawImage> raws) {
        final List<RawImage> copy = new ArrayList<>(raws);
        final String relative = relative();
        final int[] index = rawFrames;
        final int total = seriesFrames;
        worker.execute(() -> {
            for(int i=0;i<copy.size();i++) {
                RawImage r = copy.get(i);
                try {
                    Uri u = CaptureStore.saveRaw(this, r, relative, rawName(i, copy.size(), index, total));
                    synchronized(jpegs) {
                        allFiles.add(u);
                    }
                }
                catch(IOException | RuntimeException e) {
                    main.post(this::onCaptureFailed);
                }
                finally {
                    r.close();
                }
            }
        });
    }

    /** A RAW file is named after its JPEG frame, so IMG_x_7.dng belongs to IMG_x_7.jpg. */
    private String rawName(int i, int count, int[] index, int total) {
        if( index != null && index.length == count && total > 0 )
            return frameName(index[i], total, "dng");
        return frameName(i, count, "dng");
    }

    /** All pictures of this shot have arrived: go on once they are stored. */
    void onCaptureCompleted() {
        worker.execute(() -> main.post(this::afterSaved));
    }

    private void afterSaved() {
        if( phase != PHASE_IDLE )
            endNight();
        capturing = false;
        busy.setVisibility(View.GONE);
        shutter.setEnabled(true);
        ArrayList<Uri> frames;
        ArrayList<Uri> files;
        synchronized(jpegs) {
            frames = new ArrayList<>(jpegs);
            files = new ArrayList<>(allFiles);
        }
        loadThumb();
        if( frames.isEmpty() || paused )
            return;
        boolean hdr = ObPrefs.MODE_HDR.equals(ObPrefs.mode(this)) || FileNamer.isNight(seriesBase);
        if( !hdr && !ObPrefs.editAfter(this) )
            return;
        Session.start(this, seriesBase, files);
        if( frames.size() > 1 )
            ReviewActivity.open(this, frames, seriesBase);
        else
            EditActivity.openCapture(this, frames.get(0), seriesBase, false);
    }

    void onVideoState(boolean isRecording) {
        runOnUiThread(() -> {
            recording = isRecording;
            shutterDot.setBackground(dot(isRecording ? 0xFFFFFFFF : 0xFFE5484D));
            if( !isRecording )
                loadThumb();
        });
    }

    void askCameraPermission() {
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
    }

    void askAudioPermission() {
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        boolean granted = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
        if( code == REQ_CAMERA ) {
            if( granted )
                preview.retryOpenCamera();
            else
                Toast.makeText(this, R.string.ob_need_camera, Toast.LENGTH_LONG).show();
        }
        else if( code == REQ_LOCATION ) {
            if( !granted )
                ObPrefs.setFlag(this, ObPrefs.LOCATION, false);
            applyLocation();
        }
        else if( code == REQ_AUDIO )
            preview.retryOpenCamera();
    }

    private void loadThumb() {
        final String bucket = ObPrefs.folder(this);
        worker.execute(() -> {
            PhotoItem latest = null;
            for(PhotoItem p : MediaRepo.query(getApplicationContext(), bucket)) {
                if( latest == null || p.date > latest.date )
                    latest = p;
            }
            final Bitmap b = latest == null ? null : MediaRepo.thumbnail(getApplicationContext(), latest, Ui.dp(this, 96));
            main.post(() -> thumb.setImageBitmap(b));
        });
    }

    @Override protected void onResume() {
        super.onResume();
        paused = false;
        cameras = CameraList.load(this);
        bridge.loadCamera();
        if( ObPrefs.location(this) )
            location.start();
        preview.onResume();
        rebuildHeader(); // settings stay reachable even if the camera does not open
        loadThumb();
        main.postDelayed(meter, METER_MS);
    }

    private void startNightTracking() {
        boolean on = nightMode() && preview.getView() instanceof TextureView;
        night.setVisibility(on ? View.VISIBLE : View.GONE);
        hideBright();
        main.removeCallbacks(nightLoop);
        nightRef = null;
        nightPressed = -1;
        phase = PHASE_IDLE;
        if( sensors != null )
            sensors.unregisterListener(gyroListener);
        if( on ) // the gyroscope is no longer used: only the image points decide (0.5.2)
            main.postDelayed(nightLoop, NIGHT_MS);
    }

    @Override protected void onPause() {
        paused = true;
        main.removeCallbacks(nightLoop);
        hideBright();
        nightPressed = -1;
        if( phase == PHASE_CHECK )
            endNight();
        if( sensors != null )
            sensors.unregisterListener(gyroListener);
        main.removeCallbacks(meter);
        location.stop();
        preview.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        preview.onDestroy();
        worker.shutdown();
        super.onDestroy();
    }
}
