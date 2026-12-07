/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.util.Log;

/** Position while the camera is open and the location switch is on. */
final class ObLocation implements LocationListener {
    private static final long MAX_AGE_MS = 5*60*1000L;
    private final LocationManager manager;
    private final Context context;
    private Location last;
    private boolean running;

    ObLocation(Context c) {
        context = c;
        manager = (LocationManager)c.getSystemService(Context.LOCATION_SERVICE);
    }

    void start() {
        if( running || manager == null )
            return;
        if( context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED )
            return;
        for(String p : manager.getProviders(true)) {
            if( !LocationManager.GPS_PROVIDER.equals(p) && !LocationManager.NETWORK_PROVIDER.equals(p) )
                continue;
            try {
                manager.requestLocationUpdates(p, 5000, 5f, this);
                running = true;
            }
            catch(SecurityException | IllegalArgumentException e) {
                Log.w("ObLocation", "no updates from " + p, e);
            }
        }
    }

    void stop() {
        if( running && manager != null )
            manager.removeUpdates(this);
        running = false;
        last = null;
    }

    Location get() {
        Location l = last;
        return l != null && System.currentTimeMillis()-l.getTime() < MAX_AGE_MS ? l : null;
    }

    @Override public void onLocationChanged(Location l) {
        if( last == null || l.hasAccuracy() && (!last.hasAccuracy() || l.getAccuracy() <= last.getAccuracy()+10) || l.getTime()-last.getTime() > 30000 )
            last = l;
    }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }
}
