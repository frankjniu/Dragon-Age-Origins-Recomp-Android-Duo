package dev.daorecompandroid.duo;

import android.app.Activity;
import android.app.Presentation;
import android.content.pm.ActivityInfo;
import android.util.Log;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import java.io.File;

/**
 * The game on the second screen and the deck on the main one (issue #11, PLAN 10.25):
 * Options -> Second screen -> "The game, the deck on the main screen".
 *
 * <p>Only the game's {@link GameSurfaceView} moves, into a {@link Presentation} on the
 * second display, and the on-screen controller with it (the owner, 2026-12-18: it follows
 * the game's display); {@link GameActivity} stays where it is, so the key focus, the options
 * panel and the sound (BUG-116: no activity of ours on the
 * second display) are as they always are. Moving the surface is the native side's surface
 * destroyed and made again, as on Home and back.
 *
 * <p>Android closes a Presentation whose display is removed (an attachment unplugged);
 * the game then comes back to the main screen ({@code lost}). A display switched off but
 * still there (the lid, BUG-110's late wake) keeps it.
 */
final class GameScreen {

    private static final String TAG = "Warden";

    private Presentation presentation;

    /** Whether the player chose the game on the second screen. */
    static boolean wanted(File filesDir) {
        return "swap".equals(Options.read(filesDir, Options.byFile("deck")));
    }

    /** The display the game shows on while it is here, else null. */
    Display display() {
        return presentation != null ? presentation.getDisplay() : null;
    }

    /**
     * Moves the game's views - the surface first, then what is drawn over it (the on-screen
     * controller) - onto the second display, if there is one; whether they moved. They keep
     * their order there. On {@code lost} they are out of every window, for the caller to put
     * back where they were.
     */
    boolean open(Activity activity, Runnable lost, View... views) {
        Display display = Deck.findDisplay(activity);
        if (display == null) {
            Log.i(TAG, "game screen: no second display - the game stays on the main one");
            return false;
        }
        Presentation shown = new Presentation(activity, display);
        Window window = shown.getWindow();
        // The game's activity keeps the key focus; the window as the activity's own is
        // (AndroidManifest: wide colour, minimal post-processing, the screen kept on). It
        // takes touch: the on-screen controller is played there.
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        window.setColorMode(ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT);
        window.setPreferMinimalPostProcessing(true);
        // Where each was, read before any moves, so putting them back in this order
        // restores the same places.
        ViewGroup[] parents = new ViewGroup[views.length];
        int[] places = new int[views.length];
        for (int i = 0; i < views.length; i++) {
            parents[i] = (ViewGroup) views[i].getParent();
            places[i] = parents[i] != null ? parents[i].indexOfChild(views[i]) : -1;
        }
        android.widget.FrameLayout content = new android.widget.FrameLayout(shown.getContext());
        for (View view : views) {
            detach(view);
            content.addView(view, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        shown.setContentView(content);
        shown.setOnDismissListener(d -> {
            if (presentation != shown) {
                return;  // closed by us
            }
            presentation = null;
            Log.w(TAG, "game screen: the second display went - the game back on the main one");
            for (View view : views) {
                detach(view);
            }
            lost.run();
        });
        try {
            presentation = shown;
            shown.show();
        } catch (RuntimeException e) {
            // WindowManager.InvalidDisplayException: gone between the two. No game on
            // the second screen is better than no game.
            Log.e(TAG, "game screen: could not be shown", e);
            presentation = null;
            for (int i = 0; i < views.length; i++) {
                detach(views[i]);
                if (parents[i] != null) {
                    parents[i].addView(views[i], places[i]);
                }
            }
            return false;
        }
        Log.i(TAG, "game screen: the game on display " + display.getDisplayId() + " ("
                + display.getName() + "), the deck on the main screen");
        return true;
    }

    /** The game gone to the background: the window too, and with it the surface. */
    void hide() {
        if (presentation != null) {
            presentation.hide();
        }
    }

    /** The game back in front. */
    void show() {
        if (presentation != null) {
            presentation.show();
        }
    }

    void close() {
        Presentation shown = presentation;
        presentation = null;
        if (shown != null) {
            shown.dismiss();
        }
    }

    private static void detach(View surface) {
        ViewGroup parent = (ViewGroup) surface.getParent();
        if (parent != null) {
            parent.removeView(surface);
        }
    }
}
