package app.local.floatingemoji;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.ImageButton;

final class FloatingSmileButton extends ImageButton {
    static final int TOUCH_SIZE_DP = 48;
    private final Paint moveRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private ValueAnimator bounce;
    private float offsetDp;

    FloatingSmileButton(Context context, FloatingIcon icon) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setBackground(null);
        setStateListAnimator(null);
        setPadding(0, 0, 0, 0);
        setScaleType(ScaleType.CENTER);
        setImageResource(icon.drawable);
        setAlpha(0.8f);
        setContentDescription("이모지 보관함 열기. 길게 눌러 위치 이동");
        moveRing.setStyle(Paint.Style.STROKE);
        moveRing.setStrokeWidth(2 * density);
        moveRing.setColor(0xff544b37);
    }

    void playEntrance() {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        // Move only the artwork inside its fixed touch target.
        bounce = ValueAnimator.ofFloat(-7, 0, -4.5f, 0, -2, 0);
        bounce.setDuration(460);
        bounce.addUpdateListener(frame -> {
            offsetDp = (float) frame.getAnimatedValue();
            invalidate();
        });
        bounce.start();
    }

    void settle() {
        if (bounce == null) return;
        bounce.cancel();
        bounce = null;
        offsetDp = 0;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(0, offsetDp * density);
        super.onDraw(canvas);
        if (isSelected()) canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, 20 * density, moveRing);
        canvas.restore();
    }

    @Override protected void onDetachedFromWindow() {
        settle();
        super.onDetachedFromWindow();
    }
}
