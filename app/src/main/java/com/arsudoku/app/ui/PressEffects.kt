package com.arsudoku.app.ui

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

object PressEffects {

    var hapticsEnabled: Boolean = true

    /**
     * Attaches a tactile spring-scale press animation and optional haptic feedback to any view.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun applyTactilePress(
        view: View,
        pressedScale: Float = 0.94f,
        onClick: (() -> Unit)? = null
    ) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (hapticsEnabled) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(90L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(220L)
                        .setInterpolator(OvershootInterpolator(2.2f))
                        .start()
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(180L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
            }
            false
        }
        if (onClick != null) {
            view.setOnClickListener { v ->
                if (hapticsEnabled) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                onClick()
            }
        }
    }

    /**
     * Smooth staggered entrance animation (subtle slide up + fade in).
     */
    fun animateEntrance(view: View, delayMs: Long = 0L, offsetY: Float = 32f) {
        view.alpha = 0f
        view.translationY = offsetY
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(380L)
            .setInterpolator(DecelerateInterpolator(1.8f))
            .start()
    }
}
