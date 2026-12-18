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
 * second display; {@link GameActivity} stays where it is, so the key focus, the options
 * panel, the on-screen controller and the sound (BUG-116: no activity of ours on the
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
     * Moves the surface onto the second display, if there is one; whether it moved. On
     * {@code lost} the surface is out of every window, for the caller to put back.
     */
    boolean open(Activity activity, View surface, Runnable lost) {
        Display display = Deck.findDisplay(activity);
        if (display == null) {
            Log.i(TAG, "game screen: no second display - the game stays on the main one");
            return false;
        }
        Presentation shown = new Presentation(activity, display);
        Window window = shown.getWindow();
        // The game's activity keeps the key focus; the window as the activity's own is
        // (AndroidManifest: wide colour, minimal post-processing, the screen kept on).
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        window.setColorMode(ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT);
        window.setPreferMinimalPostProcessing(true);
        ViewGroup parent = (ViewGroup) surface.getParent();
        int index = parent != null ? parent.indexOfChild(surface) : -1;
        if (parent != null) {
            parent.removeView(surface);
        }
        shown.setContentView(surface, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shown.setOnDismissListener(d -> {
            if (presentation != shown) {
                return;  // closed by us
            }
            presentation = null;
            Log.w(TAG, "game screen: the second display went - the game back on the main one");
            detach(surface);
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
            detach(surface);
            if (parent != null) {
                parent.addView(surface, index);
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
