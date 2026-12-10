package com.nolan.forca;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/** Jogo da Forca: guess the word letter by letter; 6 mistakes and the drawing is complete. */
public class ForcaView extends View {
    private static final int W = 240, H = 360, MAX_ERRORS = 6;
    private static final int BG = 0xFFFFF3C4, INK = 0xFF3E2723;
    private static final int COLS = 7, KX = 8, KY = 236, KW = 32, KH = 30;

    // {category, word...}; words are uppercase ASCII (no accents)
    private static final String[][] WORDS = {
        {"ANIMAL", "GATO", "CACHORRO", "CAVALO", "ELEFANTE", "GIRAFA", "MACACO", "TARTARUGA", "COELHO",
            "LEAO", "PATO", "GALINHA", "BORBOLETA", "JACARE", "BALEIA", "TUBARAO", "ZEBRA", "VACA"},
        {"FRUTA", "BANANA", "MACA", "LARANJA", "UVA", "MORANGO", "MELANCIA", "ABACAXI", "MANGA",
            "LIMAO", "PERA", "CAJU", "MELAO", "COCO"},
        {"COISA", "BOLA", "CARRO", "CASA", "LIVRO", "SAPATO", "CADEIRA", "JANELA", "BONECA",
            "BICICLETA", "CHAVE", "RELOGIO", "MESA", "AVIAO", "BARCO", "TREM", "GUITARRA"},
        {"NATUREZA", "SOL", "LUA", "ESTRELA", "NUVEM", "FLOR", "ARVORE", "CHUVA", "MONTANHA",
            "PRAIA", "RIO", "VULCAO", "ARCOIRIS"},
        {"COMIDA", "PIZZA", "BOLO", "SORVETE", "BISCOITO", "QUEIJO", "CHOCOLATE", "PAO", "LEITE",
            "ARROZ", "FEIJAO", "OVO", "SUCO"},
    };

    private final Random rnd = new Random();
    private final Paint p = new Paint();
    private final RectF r = new RectF();
    private final SharedPreferences prefs;
    private final int[] order;
    private int orderPos;
    private final boolean[] tried = new boolean[26];

    private String category, word;
    private int errors;
    private int state;           // 0 playing, 1 won, 2 lost
    private int wins;
    private float scale = 1, offX, offY;

    public ForcaView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("forca", Context.MODE_PRIVATE);
        wins = prefs.getInt("wins", 0);
        p.setAntiAlias(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        int n = 0;
        for (String[] g : WORDS) n += g.length - 1;
        order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = order[i]; order[i] = order[j]; order[j] = t;
        }
        newWord();
    }

    private void newWord() {
        int idx = order[orderPos++ % order.length];
        for (String[] g : WORDS) {
            if (idx < g.length - 1) { category = g[0]; word = g[idx + 1]; break; }
            idx -= g.length - 1;
        }
        java.util.Arrays.fill(tried, false);
        errors = 0;
        state = 0;
        invalidate();
    }

    private boolean complete() {
        for (int i = 0; i < word.length(); i++) if (!tried[word.charAt(i) - 'A']) return false;
        return true;
    }

    private void guess(int k) {
        if (state != 0 || tried[k]) return;
        tried[k] = true;
        if (word.indexOf('A' + k) < 0) {
            if (++errors >= MAX_ERRORS) state = 2;
        } else if (complete()) {
            state = 1;
            prefs.edit().putInt("wins", ++wins).commit();
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = (e.getX() - offX) / scale, y = (e.getY() - offY) / scale;
        if (state != 0) { newWord(); return true; }
        int col = (int) ((x - KX) / KW), row = (int) ((y - KY) / KH);
        if (x >= KX && y >= KY && col < COLS && row >= 0) {
            int k = row * COLS + col;
            if (k < 26) guess(k);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / (float) W, getHeight() / (float) H);
        offX = (getWidth() - W * scale) / 2;
        offY = (getHeight() - H * scale) / 2;
        c.drawColor(0xFF000000);
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);
        c.clipRect(0, 0, W, H);
        c.drawColor(BG);

        // header
        p.setColor(INK);
        p.setTextSize(15);
        c.drawText("Dica: " + category, W / 2, 20, p);
        p.setTextSize(11);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("Vitorias: " + wins, W - 6, 36, p);
        p.setTextAlign(Paint.Align.CENTER);

        drawGallows(c);
        drawWord(c);
        drawKeyboard(c);
        if (state != 0) drawResult(c);
        c.restore();
    }

    private void line(Canvas c, float a, float b, float x, float y) { c.drawLine(a, b, x, y, p); }

    private void drawGallows(Canvas c) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(5);
        p.setColor(0xFF8D6E63);
        line(c, 50, 190, 130, 190);
        line(c, 70, 190, 70, 45);
        line(c, 70, 45, 150, 45);
        line(c, 70, 70, 95, 45);
        p.setStrokeWidth(3);
        p.setColor(0xFFA1887F);
        line(c, 150, 45, 150, 68);

        p.setStrokeWidth(4);
        p.setColor(state == 2 ? 0xFFE53935 : 0xFF1E88E5);
        if (errors >= 1) c.drawCircle(150, 80, 12, p);
        if (errors >= 2) line(c, 150, 92, 150, 135);
        if (errors >= 3) line(c, 150, 100, 132, 120);
        if (errors >= 4) line(c, 150, 100, 168, 120);
        if (errors >= 5) line(c, 150, 135, 135, 165);
        if (errors >= 6) line(c, 150, 135, 165, 165);
        if (errors >= 1) {
            p.setStrokeWidth(2);
            p.setColor(INK);
            if (state == 2) {
                line(c, 144, 75, 148, 79); line(c, 148, 75, 144, 79);
                line(c, 152, 75, 156, 79); line(c, 156, 75, 152, 79);
            } else {
                c.drawPoint(146, 77, p); c.drawPoint(154, 77, p);
            }
            c.drawLine(145, 86, 155, 86, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1);
        p.setTextSize(11);
        p.setColor(INK);
        c.drawText("Erros: " + errors + "/" + MAX_ERRORS, 190, 190, p);
    }

    private void drawWord(Canvas c) {
        int n = word.length();
        float cell = Math.min(24, (W - 12) / (float) n);
        float x0 = (W - cell * n) / 2;
        p.setTextSize(cell * 0.9f);
        for (int i = 0; i < n; i++) {
            float x = x0 + i * cell;
            p.setColor(INK);
            c.drawRect(x + 2, 222, x + cell - 2, 224, p);
            boolean show = tried[word.charAt(i) - 'A'] || state == 2;
            if (show) {
                p.setColor(state == 2 && !tried[word.charAt(i) - 'A'] ? 0xFFE53935 : INK);
                c.drawText(String.valueOf(word.charAt(i)), x + cell / 2, 219, p);
            }
        }
    }

    private void drawKeyboard(Canvas c) {
        p.setTextSize(16);
        for (int k = 0; k < 26; k++) {
            float x = KX + (k % COLS) * KW, y = KY + (k / COLS) * KH;
            r.set(x + 2, y + 2, x + KW - 2, y + KH - 2);
            if (tried[k]) p.setColor(word.indexOf('A' + k) >= 0 ? 0xFF7CB342 : 0xFFBDBDBD);
            else p.setColor(0xFFFFFFFF);
            c.drawRoundRect(r, 6, 6, p);
            p.setColor(tried[k] ? 0xFF757575 : INK);
            if (tried[k] && word.indexOf('A' + k) >= 0) p.setColor(0xFFFFFFFF);
            c.drawText(String.valueOf((char) ('A' + k)), x + KW / 2, y + 21, p);
        }
    }

    private void drawResult(Canvas c) {
        r.set(20, 100, W - 20, 160);
        p.setColor(0xE6FFFFFF);
        c.drawRoundRect(r, 12, 12, p);
        p.setColor(state == 1 ? 0xFF43A047 : 0xFFE53935);
        p.setTextSize(20);
        c.drawText(state == 1 ? "Parabens!" : "Era: " + word, W / 2, 130, p);
        p.setColor(INK);
        p.setTextSize(11);
        c.drawText("Toque para continuar", W / 2, 150, p);
    }
}
