/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import org.openbracket.core.QualityStats;

/**
 * Charts of the quality tab: the histogram of brightness (filled) with red, green and blue as
 * lines and marks for clipped shadows and highlights, and the sharpness of a 3 by 3 grid over the
 * picture, brighter for sharper, relative to the sharpest cell.
 */
final class QualityView extends View {
    private QualityStats q;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            frame = new Paint(Paint.ANTI_ALIAS_FLAG);

    QualityView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 1.5f));
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(Ui.dp(c, 1));
        frame.setColor(0xFF3A3F45);
        text.setColor(0xFFD4D7DA);
        text.setTextSize(Ui.dp(c, 11));
    }

    void show(QualityStats stats) {
        q = stats;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, Ui.dp(getContext(), 150) + width/3 + Ui.dp(getContext(), 30));
    }

    @Override protected void onDraw(Canvas c) {
        if( q == null )
            return;
        Context ctx = getContext();
        float pad = Ui.dp(ctx, 4), top = Ui.dp(ctx, 16), hh = Ui.dp(ctx, 120), w = getWidth()-2*pad;
        c.drawText(ctx.getString(net.sourceforge.opencamera.R.string.ob_q_histogram), pad, top-Ui.dp(ctx, 4), text);
        c.drawRect(pad, top, pad+w, top+hh, frame);
        int max = 1;
        for(int i=2;i<254;i++) // the clipped ends would squash the rest
            max = Math.max(max, Math.max(q.luma[i], Math.max(q.red[i], Math.max(q.green[i], q.blue[i]))));
        Path p = new Path();
        p.moveTo(pad, top+hh);
        for(int i=0;i<256;i++)
            p.lineTo(pad+w*i/255f, top+hh-hh*Math.min(1f, q.luma[i]/(float)max));
        p.lineTo(pad+w, top+hh);
        p.close();
        fill.setColor(0x66D4D7DA);
        c.drawPath(p, fill);
        int[] colours = {0xCCE5484D, 0xCC4CD48A, 0xCC5B9BFF};
        int[][] hist = {q.red, q.green, q.blue};
        for(int k=0;k<3;k++) {
            Path l = new Path();
            for(int i=0;i<256;i++) {
                float x = pad+w*i/255f, y = top+hh-hh*Math.min(1f, hist[k][i]/(float)max);
                if( i == 0 )
                    l.moveTo(x, y);
                else
                    l.lineTo(x, y);
            }
            line.setColor(colours[k]);
            c.drawPath(l, line);
        }
        // clipped ends as bars
        fill.setColor(0xCCE5484D);
        float bar = Ui.dp(ctx, 4);
        if( q.shadowClip > 0.5 )
            c.drawRect(pad, top, pad+bar, top+hh, fill);
        if( q.highlightClip > 0.5 )
            c.drawRect(pad+w-bar, top, pad+w, top+hh, fill);
        // sharpness grid
        float gy = top+hh+Ui.dp(ctx, 26), gw = w, gh = w/3;
        c.drawText(ctx.getString(net.sourceforge.opencamera.R.string.ob_q_sharp_grid), pad, gy-Ui.dp(ctx, 4), text);
        double best = 1e-6;
        for(double s : q.sharpness)
            best = Math.max(best, s);
        Paint num = new Paint(text);
        num.setTextAlign(Paint.Align.CENTER);
        num.setTextSize(Ui.dp(ctx, 13));
        for(int i=0;i<9;i++) {
            float x0 = pad+gw*(i%3)/3f, y0 = gy+gh*(i/3)/3f;
            float k = (float)(q.sharpness[i]/best);
            int g = (int)(40+180*k);
            fill.setColor(0xFF000000|(g/3<<16)|(g<<8)|(g/2));
            c.drawRect(x0+1, y0+1, x0+gw/3-1, y0+gh/3-1, fill);
            num.setColor(k > 0.6f ? 0xFF10140F : 0xFFF2F3F4);
            c.drawText(Math.round(k*100) + " %", x0+gw/6, y0+gh/6+Ui.dp(ctx, 5), num);
        }
    }
}
