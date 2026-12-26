package com.example.gridburst;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(new GameView(this));
    }

    static class GameView extends View {
        private static final int N = 8;

        // Each shape is a list of {row, column} cells
        private static final int[][][] SHAPES = {
            {{0,0}},
            {{0,0},{0,1}},
            {{0,0},{1,0}},
            {{0,0},{0,1},{0,2}},
            {{0,0},{1,0},{2,0}},
            {{0,0},{0,1},{0,2},{0,3}},
            {{0,0},{1,0},{2,0},{3,0}},
            {{0,0},{0,1},{1,0},{1,1}},
            {{0,0},{1,0},{1,1}},
            {{0,1},{1,0},{1,1}},
            {{0,0},{0,1},{1,0}},
            {{0,0},{0,1},{1,1}},
            {{0,0},{0,1},{0,2},{1,1}},
            {{0,1},{1,0},{1,1},{1,2}},
            {{0,0},{0,1},{1,1},{1,2}},
            {{0,1},{0,2},{1,0},{1,1}},
            {{0,0},{0,1},{0,2},{1,0},{1,1},{1,2},{2,0},{2,1},{2,2}}
        };

        private static final int[] COLORS = {
            0xFFFF6B6B, 0xFFFFC145, 0xFF3DDC97, 0xFF4EA8FF, 0xFFB388FF
        };

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random random = new Random();
        private final SharedPreferences prefs;

        private final int[][] board = new int[N][N];   // 0 = empty, else color
        private final int[][][] pieces = new int[3][][];
        private final int[] pieceColors = new int[3];

        private int score, best;
        private boolean gameOver;
        private int dragging = -1;
        private float dragX, dragY;
        private float cell, boardLeft, boardTop, trayTop;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("gridburst", Context.MODE_PRIVATE);
            best = prefs.getInt("best", 0);
            newGame();
        }

        private void newGame() {
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++) board[r][c] = 0;
            score = 0;
            gameOver = false;
            dragging = -1;
            dealPieces();
            invalidate();
        }

        private void dealPieces() {
            for (int i = 0; i < 3; i++) {
                pieces[i] = SHAPES[random.nextInt(SHAPES.length)];
                pieceColors[i] = COLORS[random.nextInt(COLORS.length)];
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            cell = Math.min(w * 0.94f / N, h * 0.58f / N);
            boardLeft = (w - cell * N) / 2f;
            boardTop = h * 0.16f;
            trayTop = boardTop + cell * N + cell * 0.5f;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFF141A2E);

            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(Color.WHITE);
            paint.setTextSize(cell * 1.1f);
            canvas.drawText(String.valueOf(score), getWidth() / 2f, boardTop - cell * 0.6f, paint);
            paint.setTextSize(cell * 0.45f);
            canvas.drawText("BEST " + best, getWidth() / 2f, boardTop - cell * 1.9f, paint);

            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++)
                    drawCell(canvas, boardLeft + c * cell, boardTop + r * cell, cell,
                             board[r][c] == 0 ? 0xFF252D47 : board[r][c]);

            for (int i = 0; i < 3; i++) {
                if (pieces[i] == null || i == dragging) continue;
                float small = cell * 0.5f;
                float slot = getWidth() / 3f;
                float x = slot * i + (slot - width(pieces[i]) * small) / 2f;
                drawPiece(canvas, pieces[i], x, trayTop, small, pieceColors[i]);
            }

            if (dragging >= 0) {
                int[][] p = pieces[dragging];
                float left = dragLeft(p), top = dragTop(p);
                int row = Math.round((top - boardTop) / cell);
                int col = Math.round((left - boardLeft) / cell);

                // Faint preview of where the piece will land
                if (fits(p, row, col)) {
                    drawPiece(canvas, p, boardLeft + col * cell, boardTop + row * cell, cell,
                              (pieceColors[dragging] & 0x00FFFFFF) | 0x55000000);
                }
                drawPiece(canvas, p, left, top, cell, pieceColors[dragging]);
            }

            if (gameOver) {
                canvas.drawColor(0xCC000000);
                paint.setColor(Color.WHITE);
                paint.setTextSize(cell);
                canvas.drawText("GAME OVER", getWidth() / 2f, getHeight() / 2f, paint);
                paint.setTextSize(cell * 0.5f);
                canvas.drawText("Tap to play again", getWidth() / 2f, getHeight() / 2f + cell, paint);
            }
        }

        private void drawCell(Canvas canvas, float x, float y, float size, int color) {
            paint.setColor(color);
            float gap = size * 0.05f;
            canvas.drawRoundRect(new RectF(x + gap, y + gap, x + size - gap, y + size - gap),
                                 size * 0.18f, size * 0.18f, paint);
        }

        private void drawPiece(Canvas canvas, int[][] p, float x, float y, float size, int color) {
            for (int[] b : p) drawCell(canvas, x + b[1] * size, y + b[0] * size, size, color);
        }

        private int width(int[][] p) {
            int max = 0;
            for (int[] b : p) max = Math.max(max, b[1] + 1);
            return max;
        }

        private int height(int[][] p) {
            int max = 0;
            for (int[] b : p) max = Math.max(max, b[0] + 1);
            return max;
        }

        // The dragged piece floats above the finger so you can see it
        private float dragLeft(int[][] p) {
            return dragX - width(p) * cell / 2f;
        }

        private float dragTop(int[][] p) {
            return dragY - height(p) * cell - cell;
        }

        private boolean fits(int[][] p, int row, int col) {
            for (int[] b : p) {
                int r = row + b[0], c = col + b[1];
                if (r < 0 || r >= N || c < 0 || c >= N || board[r][c] != 0) return false;
            }
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            dragX = e.getX();
            dragY = e.getY();

            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (gameOver) {
                        newGame();
                    } else if (dragY >= trayTop - cell * 0.5f) {
                        int i = Math.max(0, Math.min(2, (int) (dragX / (getWidth() / 3f))));
                        if (pieces[i] != null) dragging = i;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (dragging >= 0) {
                        int[][] p = pieces[dragging];
                        int row = Math.round((dragTop(p) - boardTop) / cell);
                        int col = Math.round((dragLeft(p) - boardLeft) / cell);
                        if (fits(p, row, col)) place(row, col);
                        dragging = -1;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    dragging = -1;
                    break;
            }
            invalidate();
            return true;
        }

        private void place(int row, int col) {
            int[][] p = pieces[dragging];
            for (int[] b : p) board[row + b[0]][col + b[1]] = pieceColors[dragging];
            score += p.length;
            pieces[dragging] = null;
            clearLines();

            if (score > best) {
                best = score;
                prefs.edit().putInt("best", best).apply();
            }
            if (pieces[0] == null && pieces[1] == null && pieces[2] == null) dealPieces();
            gameOver = !anyMoveLeft();
        }

        private void clearLines() {
            boolean[] fullRow = new boolean[N];
            boolean[] fullCol = new boolean[N];
            int lines = 0;

            // Find all full lines first, so crossing lines both count
            for (int i = 0; i < N; i++) {
                fullRow[i] = true;
                fullCol[i] = true;
                for (int j = 0; j < N; j++) {
                    if (board[i][j] == 0) fullRow[i] = false;
                    if (board[j][i] == 0) fullCol[i] = false;
                }
                if (fullRow[i]) lines++;
                if (fullCol[i]) lines++;
            }

            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++)
                    if (fullRow[r] || fullCol[c]) board[r][c] = 0;

            score += 10 * lines * lines;   // bonus for clearing several at once
        }

        private boolean anyMoveLeft() {
            for (int[][] p : pieces) {
                if (p == null) continue;
                for (int r = 0; r < N; r++)
                    for (int c = 0; c < N; c++)
                        if (fits(p, r, c)) return true;
            }
            return false;
        }
    }
}
