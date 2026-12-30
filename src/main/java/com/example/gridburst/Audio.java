package com.example.gridburst;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import java.io.IOException;

/** Effects, voice, music and vibration. Where every sound comes from is listed in SOUNDS.md. */
final class Audio {
    static final int PICK = 0, PLACE = 1, BLAST = 2, BLAST2 = 3, OVER = 4, AGAIN = 5, BEST = 6, WIN = 7;
    static final int WORD = 8;   // WORD + tier: the spoken praise
    private static final String[] FILES = {
        "pick", "place", "blast", "blast2", "over", "again", "best", "win",
        "good", "great", "perfect", "excellent", "unbelievable", "unexpected"
    };
    private static final float MUSIC_LEVEL = 0.26f, DUCKED_LEVEL = 0.08f;

    boolean musicOn = true, soundOn = true, buzzOn = true;

    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).build();
    private final int[] ids = new int[FILES.length];
    private final int[] streams = new int[FILES.length];
    private final Vibrator vibrator;
    private SoundPool pool;
    private MediaPlayer music;
    private boolean active = true, quiet;
    private long duckUntil;
    private float level = MUSIC_LEVEL;

    Audio(Context context) {
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        try {
            pool = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attributes).build();
            for (int i = 0; i < FILES.length; i++) {
                try (AssetFileDescriptor file = context.getAssets().openFd("sound/" + FILES[i] + ".ogg")) {
                    ids[i] = pool.load(file, 1);
                }
            }
        } catch (IOException | RuntimeException e) {
            // the game still works if a sound cannot be read
        }
        music = loadMusic(context);
    }

    private MediaPlayer loadMusic(Context context) {
        MediaPlayer player = new MediaPlayer();
        try (AssetFileDescriptor file = context.getAssets().openFd("sound/music.ogg")) {
            player.setAudioAttributes(attributes);
            player.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            player.setLooping(true);
            player.setVolume(MUSIC_LEVEL, MUSIC_LEVEL);
            player.prepare();
            return player;
        } catch (IOException | RuntimeException e) {
            player.release();
            return null;   // play without music if it cannot be read
        }
    }

    void play(int sound) {
        play(sound, 1f, 1f);
    }

    void play(int sound, float volume, float rate) {
        if (!soundOn || !active || pool == null) return;
        streams[sound] = pool.play(ids[sound], volume, volume, 1, 0, rate);
        // for automatic testing: a stream number of 0 would mean that the sound did not play
        if (Log.isLoggable("BlasterTest", Log.DEBUG)) {
            Log.d("BlasterTest", "sound " + FILES[sound] + " stream=" + streams[sound]
                    + " music=" + (music != null && music.isPlaying()));
        }
    }

    /** Says a praise word, with the music turned down so that it is heard clearly. */
    void say(int tier, long now) {
        play(WORD + tier);
        if (soundOn) duckUntil = now + 1600;
    }

    void stopJingles() {
        if (pool == null) return;
        for (int sound : new int[]{OVER, AGAIN, BEST, WIN}) pool.stop(streams[sound]);
    }

    /** The music rests while a win or game over tune plays. */
    void setQuiet(boolean nowQuiet) {
        if (quiet == nowQuiet) return;
        quiet = nowQuiet;
        updateMusic();
    }

    void setActive(boolean nowActive) {
        active = nowActive;
        if (pool != null) {
            if (active) pool.autoResume();
            else pool.autoPause();
        }
        updateMusic();
    }

    void updateMusic() {
        if (music == null) return;
        if (musicOn && active && !quiet) {
            if (!music.isPlaying()) music.start();
        } else if (music.isPlaying()) {
            music.pause();
        }
    }

    // Called every frame: slides the music volume down under the voice and back up
    void update(long now) {
        float wanted = now < duckUntil ? DUCKED_LEVEL : MUSIC_LEVEL;
        if (music == null || Math.abs(wanted - level) < 0.004f) return;
        level += (wanted - level) * 0.14f;
        music.setVolume(level, level);
    }

    /** One short bump. Strength runs from 1 to 255. */
    @SuppressWarnings("deprecation")
    void buzz(int millis, int strength) {
        if (!buzzOn || vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(millis, strength), attributes);
        } else {
            vibrator.vibrate(millis, attributes);
        }
    }

    /** Several bumps: timings are pause, buzz, pause, buzz... */
    @SuppressWarnings("deprecation")
    void rumble(long... timings) {
        if (!buzzOn || vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createWaveform(timings, -1), attributes);
        } else {
            vibrator.vibrate(timings, -1, attributes);
        }
    }

    void release() {
        if (pool != null) pool.release();
        if (music != null) music.release();
        pool = null;
        music = null;
    }
}
