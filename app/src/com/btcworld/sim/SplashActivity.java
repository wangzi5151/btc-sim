package com.btcworld.sim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.ScaleAnimation;
import android.view.animation.TranslateAnimation;

/** 开屏：入场动画 + 仅此处一次性免责声明，进入主界面后不再重复提醒 */
public class SplashActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        playEnterAnimation();

        new AlertDialog.Builder(this, R.style.DarkDialog)
                .setTitle(R.string.disclaimer_title)
                .setMessage(R.string.disclaimer_msg)
                .setCancelable(false)
                .setPositiveButton(R.string.disclaimer_ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        go();
                    }
                })
                .show();
    }

    /** 图标弹跳缩放 + 标题上移淡入 */
    private void playEnterAnimation() {
        View icon = findViewById(R.id.splashIcon);
        ScaleAnimation bounce = new ScaleAnimation(0.68f, 1.05f, 0.68f, 1.05f,
                Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f);
        bounce.setDuration(560);
        bounce.setInterpolator(new DecelerateInterpolator());
        icon.startAnimation(bounce);

        View title = findViewById(R.id.splashTitle);
        AnimationSet set = new AnimationSet(true);
        TranslateAnimation move = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f,
                Animation.RELATIVE_TO_SELF, 0.4f, Animation.RELATIVE_TO_SELF, 0f);
        move.setDuration(620);
        AlphaAnimation fade = new AlphaAnimation(0f, 1f);
        fade.setDuration(620);
        set.addAnimation(move);
        set.addAnimation(fade);
        set.setStartOffset(140);
        set.setInterpolator(new DecelerateInterpolator());
        title.startAnimation(set);
    }

    private void go() {
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
}
