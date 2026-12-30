package com.example.gridburst;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;

import java.io.IOException;
import java.io.InputStream;

/** The pictures and the lettering. They are drawn by tools/make_art.py. */
final class Art {
    final Bitmap background, board, stone, flash, ghost, glow, spark, beamH, beamV, logo, starOn, starOff;
    final Bitmap newBest, noSpace, gameOver, levelDone;
    final Bitmap gear, back, crown, sound, music, vibe, restart, home, close, swap, lock;
    final Bitmap[] gem = new Bitmap[Puzzle.COLOURS];
    final Bitmap[] shard = new Bitmap[Puzzle.COLOURS];
    final Bitmap[] word = new Bitmap[6];   // in the order of Puzzle.GOOD ... Puzzle.UNEXPECTED
    final Typeface font;

    Art(Context context) {
        background = load(context, "bg.jpg");
        board = load(context, "board.png");
        stone = load(context, "stone.png");
        flash = load(context, "flash.png");
        ghost = load(context, "ghost.png");
        glow = load(context, "glow.png");
        spark = load(context, "spark.png");
        beamH = load(context, "beam_h.png");
        beamV = load(context, "beam_v.png");
        logo = load(context, "logo.png");
        starOn = load(context, "star_on.png");
        starOff = load(context, "star_off.png");
        newBest = load(context, "word_newbest.png");
        noSpace = load(context, "word_nospace.png");
        gameOver = load(context, "word_gameover.png");
        levelDone = load(context, "word_leveldone.png");
        gear = load(context, "icon_gear.png");
        back = load(context, "icon_back.png");
        crown = load(context, "icon_crown.png");
        sound = load(context, "icon_sound.png");
        music = load(context, "icon_music.png");
        vibe = load(context, "icon_vibe.png");
        restart = load(context, "icon_restart.png");
        home = load(context, "icon_home.png");
        close = load(context, "icon_close.png");
        swap = load(context, "icon_swap.png");
        lock = load(context, "icon_lock.png");
        for (int i = 0; i < Puzzle.COLOURS; i++) {
            gem[i] = load(context, "gem" + (i + 1) + ".png");
            shard[i] = load(context, "shard" + (i + 1) + ".png");
        }
        String[] words = {"good", "great", "perfect", "excellent", "unbelievable", "unexpected"};
        for (int i = 0; i < words.length; i++) word[i] = load(context, "word_" + words[i] + ".png");
        font = Typeface.createFromAsset(context.getAssets(), "fonts/LilitaOne-Regular.ttf");
    }

    private static Bitmap load(Context context, String name) {
        try (InputStream in = context.getAssets().open("art/" + name)) {
            Bitmap picture = BitmapFactory.decodeStream(in);
            if (picture == null) throw new IllegalStateException("Cannot read picture " + name);
            return picture;
        } catch (IOException e) {
            throw new IllegalStateException("Missing picture " + name, e);
        }
    }
}
