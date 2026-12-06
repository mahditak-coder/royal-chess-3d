package com.royalchess;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.SoundPool;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.royalchess.engine.AiEngine;
import com.royalchess.engine.Move;
import com.royalchess.engine.Position;
import com.royalchess.gfx.GlRenderer;

import java.util.ArrayList;
import java.util.List;

/** Royal Chess 3D — single activity, fully offline. */
public class ChessActivity extends Activity {
    private static final String PREFS = "royal_chess_3d";
    private Position pos = new Position();
    private GlRenderer renderer;
    private GLSurfaceView glView;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<String> sanHistory = new ArrayList<>();
    private final List<String> fenHistory = new ArrayList<>();
    private String startFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private int selected = -1;
    private int[] hints = new int[0];
    private boolean aiThinking = false, finished = false;
    private int gameToken = 0;
    private AlertDialog settingsDialog;
    private AiEngine aiRef;
    private Thread aiThread;

    // settings
    private int lang = 0, level = 1, theme = 0, pieceSet = 0, quality = 1;
    private boolean soundOn = true, shadowsOn = true, hintsOn = true, clockOn = false;
    private boolean vsAI = true, humanWhite = true;
    private int clockMinutes = 5;
    private long whiteTime = 300000, blackTime = 300000, lastTick = 0;
    private final Runnable clockRunnable = new Runnable() {
        @Override public void run() {
            if (!clockOn || finished) return;
            long now = SystemClock.elapsedRealtime();
            long dt = Math.max(0, now - lastTick);
            lastTick = now;
            if (!aiThinking) {
                if (pos.whiteToMove) whiteTime -= dt; else blackTime -= dt;
            }
            if (whiteTime <= 0 || blackTime <= 0) {
                whiteTime = Math.max(0, whiteTime);
                blackTime = Math.max(0, blackTime);
                finished = true;
                play(sndEnd);
                toast(t("زمان تمام شد", "Time out"));
                refresh();
                return;
            }
            updateClockText();
            ui.postDelayed(this, 1000);
        }
    };

    private TextView statusText, infoText, clockText;
    private SoundPool soundPool;
    private int sndMove, sndCapture, sndCheck, sndEnd, sndSelect;

    private String t(String fa, String en) { return lang == 0 ? fa : en; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadSettings();
        setupSound();
        buildUi();
        renderer.setOptions(theme, pieceSet, quality, shadowsOn);
        renderer.setView(1);

        if (getPrefs().contains("saved_fen") && getPrefs().getString("saved_fen", "").length() > 10) {
            new AlertDialog.Builder(this)
                .setTitle(t("ادامه بازی", "Resume game"))
                .setMessage(t("یک بازی ذخیرهشده پیدا شد. میخواهید ادامه دهید؟", "A saved game was found. Continue it?"))
                .setPositiveButton(t("ادامه", "Continue"), (d, w) -> loadGame())
                .setNegativeButton(t("بازی جدید", "New game"), (d, w) -> resetGame(vsAI, humanWhite))
                .show();
        } else {
            resetGame(vsAI, humanWhite);
            if (!getPrefs().getBoolean("tutorial_seen", false)) ui.postDelayed(this::showTutorial, 500);
        }
        if (clockOn) startClock();
    }

    private SharedPreferences getPrefs() { return getSharedPreferences(PREFS, MODE_PRIVATE); }

    private void loadSettings() {
        SharedPreferences p = getPrefs();
        lang = p.getInt("lang", 0); level = p.getInt("level", 1);
        theme = p.getInt("theme", 0); pieceSet = p.getInt("pieceSet", 0);
        quality = p.getInt("quality", 1);
        soundOn = p.getBoolean("sound", true); shadowsOn = p.getBoolean("shadows", true);
        hintsOn = p.getBoolean("hints", true); clockOn = p.getBoolean("clock", false);
        clockMinutes = p.getInt("clockMinutes", 5);
        vsAI = p.getBoolean("vsAI", true); humanWhite = p.getBoolean("humanWhite", true);
        whiteTime = blackTime = clockMinutes * 60000L;
    }
    private void saveSettings() {
        getPrefs().edit()
            .putInt("lang", lang).putInt("level", level).putInt("theme", theme)
            .putInt("pieceSet", pieceSet).putInt("quality", quality)
            .putBoolean("sound", soundOn).putBoolean("shadows", shadowsOn)
            .putBoolean("hints", hintsOn).putBoolean("clock", clockOn)
            .putInt("clockMinutes", clockMinutes)
            .putBoolean("vsAI", vsAI).putBoolean("humanWhite", humanWhite).apply();
    }

    private void setupSound() {
        try {
            soundPool = new SoundPool.Builder().setMaxStreams(4).build();
            sndMove = soundPool.load(this, R.raw.move, 1);
            sndCapture = soundPool.load(this, R.raw.capture, 1);
            sndCheck = soundPool.load(this, R.raw.check, 1);
            sndEnd = soundPool.load(this, R.raw.endgame, 1);
            sndSelect = soundPool.load(this, R.raw.select, 1);
        } catch (Throwable e) { soundPool = null; }
    }
    private void play(int sound) { if (soundOn && soundPool != null) try { soundPool.play(sound, 0.7f, 0.7f, 1, 0, 1f); } catch (Throwable ignored) {} }

    private void buildUi() {
        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        renderer = new GlRenderer(() -> glView.requestRender());
        glView.setRenderer(renderer);
        glView.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        glView.setOnTouchListener(this::onTouch);

        FrameLayout root = new FrameLayout(this);
        root.addView(glView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(14, 9, 14, 9);
        top.setBackground(panelBackground(Color.argb(186, 8, 12, 20), Color.argb(90, 220, 190, 130)));
        statusText = new TextView(this);
        statusText.setTextColor(Color.WHITE);
        statusText.setTextSize(15);
        infoText = new TextView(this);
        infoText.setTextColor(Color.argb(220, 230, 230, 230));
        infoText.setTextSize(11);
        clockText = new TextView(this);
        clockText.setTextColor(Color.argb(255, 255, 214, 120));
        clockText.setTextSize(12);
        top.addView(statusText); top.addView(infoText); top.addView(clockText);
        root.addView(top, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(9, 7, 9, 7);
        bar.setBackground(panelBackground(Color.argb(196, 8, 12, 20), Color.argb(70, 210, 180, 120)));
        bar.addView(button(t("عمومی", "Menu"), v -> showMainMenu()));
        bar.addView(button(t("تنظیمات", "Settings"), v -> showSettings()));
        bar.addView(button(t("حرکات", "Moves"), v -> showMoves()));
        bar.addView(button(t("↶", "Undo"), v -> undo()));
        bar.addView(button(t("نما", "View"), v -> cycleView()));
        root.addView(bar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL));
        setContentView(root);
        refresh();
    }

    private GradientDrawable panelBackground(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(10f);
        d.setColor(fill);
        d.setStroke(1, stroke);
        return d;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setTextColor(Color.rgb(245, 238, 220));
        b.setMinimumWidth(0);
        b.setPadding(11, 6, 11, 6);
        b.setBackground(panelBackground(Color.argb(220, 28, 33, 44), Color.argb(120, 210, 180, 120)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(3, 0, 3, 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private boolean onTouch(View v, MotionEvent e) {
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touchStartX = e.getX(); touchStartY = e.getY();
                lastX = e.getX(); lastY = e.getY();
                dragged = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                pinchDist = distance(e);
                dragged = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() >= 2) {
                    float d = distance(e);
                    if (pinchDist > 1f) renderer.zoom(pinchDist / d);
                    pinchDist = d;
                    dragged = true;
                } else {
                    float dx = e.getX() - lastX, dy = e.getY() - lastY;
                    if (Math.abs(e.getX() - touchStartX) + Math.abs(e.getY() - touchStartY) > 12) dragged = true;
                    if (dragged) renderer.rotate(dx, dy);
                }
                lastX = e.getX(); lastY = e.getY();
                glView.requestRender();
                break;
            case MotionEvent.ACTION_UP:
                if (!dragged && e.getPointerCount() == 1) handlePick(renderer.pick(e.getX(), e.getY()));
                break;
            default: break;
        }
        return true;
    }
    private float touchStartX, touchStartY, lastX, lastY, pinchDist = 0;
    private boolean dragged = false;
    private float distance(MotionEvent e) {
        float dx = e.getX(0) - e.getX(1), dy = e.getY(0) - e.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private void handlePick(int sq) {
        if (sq < 0 || finished || aiThinking) return;
        if (vsAI && (pos.whiteToMove != humanWhite)) return;
        int piece = pos.board[sq];
        if (selected >= 0) {
            for (int h : hints) if (h == sq) {
                Move chosen = null;
                for (Move m : pos.legalMoves())
                    if (m.from == selected && m.to == sq) {
                        if (m.promotion != 0) { showPromotion(m); return; }
                        chosen = m; break;
                    }
                if (chosen != null) { makeMove(chosen); return; }
            }
        }
        if (piece != 0 && (piece > 0) == pos.whiteToMove) {
            selected = sq;
            List<Move> legal = pos.legalMoves();
            List<Integer> hs = new ArrayList<>();
            for (Move m : legal) if (m.from == sq) hs.add(m.to);
            hints = new int[hs.size()];
            for (int i = 0; i < hs.size(); i++) hints[i] = hs.get(i);
            play(sndSelect);
        } else { selected = -1; hints = new int[0]; }
        pushRendererState();
    }

    private void makeMove(Move m) {
        boolean capture = m.isCapture();
        String san = pos.toSan(m);
        pos.makeMove(m);
        fenHistory.add(pos.toFen());
        sanHistory.add(san);
        renderer.animate(m);
        selected = -1; hints = new int[0];
        lastFrom = m.from; lastTo = m.to;
        pushRendererState();
        play(capture ? sndCapture : sndMove);
        saveGame();
        refresh();
        Position.Result res = pos.result();
        if (res != Position.Result.ONGOING) { finishGame(res); return; }
        if (pos.sideInCheck()) play(sndCheck);
        if (vsAI && (pos.whiteToMove != humanWhite)) scheduleAi();
    }

    private int lastFrom = -1, lastTo = -1;
    private void pushRendererState() {
        renderer.setPosition(pos);
        renderer.setSelected(selected);
        renderer.setHints(hintsOn ? hints : new int[0]);
        renderer.setLastMove(lastFrom, lastTo);
        glView.requestRender();
    }

    private void showPromotion(Move base) {
        String[] names = lang == 0
            ? new String[]{"شاهزاده (وزیر)", "رخ", "فیل", "اسب"}
            : new String[]{"Queen", "Rook", "Bishop", "Knight"};
        final int[] types = {Position.QUEEN, Position.ROOK, Position.BISHOP, Position.KNIGHT};
        new AlertDialog.Builder(this).setTitle(t("انتخاب مهره", "Promote to"))
            .setItems(names, (d, which) -> {
                for (Move m : pos.legalMoves())
                    if (m.from == base.from && m.to == base.to && m.promotion == types[which]) { makeMove(m); break; }
            }).setNegativeButton(t("لغو", "Cancel"), null).show();
    }

    private void scheduleAi() {
        cancelAi();
        aiThinking = true;
        refresh();
        final Position snapshot = pos.copy();
        final int token = gameToken;
        aiRef = new AiEngine();
        aiThread = new Thread(() -> {
            final Move m = aiRef.chooseMove(snapshot, level);
            final AiEngine.Stats st = aiRef.getStats();
            ui.post(() -> {
                if (token != gameToken) return;
                aiThinking = false;
                if (m == null || finished) { refresh(); return; }
                // The human cannot move while the AI thinks, so the position is unchanged.
                for (Move legal : pos.legalMoves()) {
                    if (legal.equals(m)) { makeMove(legal); break; }
                }
                infoText.setText(t("هوش مصنوعی: ", "AI: ") + st.depth + t(" عمق، ", " ply, ")
                        + st.nodes + t(" گره، ", " nodes, ") + st.millis + " ms");
            });
        }, "royal-chess-ai");
        aiThread.start();
    }
    private void cancelAi() {
        if (aiRef != null) aiRef.stop();
        aiThinking = false;
    }

    private void refresh() {
        String turn = pos.whiteToMove ? t("سفید", "White") : t("سیاه", "Black");
        String state;
        Position.Result res = pos.result();
        if (res == Position.Result.ONGOING)
            state = pos.sideInCheck() ? t(" — کیش", " — Check") : "";
        else state = " — " + pos.resultText(lang == 0);
        statusText.setText(t("نوبت: ", "Turn: ") + turn + state);
        infoText.setText(t("حرکت ", "Move ") + pos.fullmove + (vsAI
                ? (lang == 0 ? " | حریف: " + AiEngine.LEVEL_NAMES_FA[level]
                             : " | Level: " + AiEngine.LEVEL_NAMES_EN[level])
                : (lang == 0 ? " | دو نفره" : " | Two players")));
        updateClockText();
    }

    private void finishGame(Position.Result res) {
        finished = true;
        cancelAi();
        play(sndEnd);
        new AlertDialog.Builder(this).setTitle(t("پایان بازی", "Game over"))
            .setMessage(pos.resultText(lang == 0))
            .setPositiveButton(t("بازی جدید", "New game"), (d, w) -> resetGame(vsAI, humanWhite))
            .setNegativeButton(t("بستن", "Close"), null).show();
        refresh();
    }

    private void resetGame(boolean vs, boolean humanWhite) {
        cancelAi();
        gameToken++;
        pos.reset();
        vsAI = vs; this.humanWhite = humanWhite;
        sanHistory.clear(); fenHistory.clear();
        startFen = pos.toFen();
        fenHistory.add(startFen); // initial position is always the first snapshot
        selected = -1; hints = new int[0]; lastFrom = lastTo = -1;
        finished = false;
        whiteTime = blackTime = clockMinutes * 60000L;
        startClock();
        renderer.setPosition(pos);
        pushRendererState();
        refresh();
        saveSettings(); saveGame();
        if (vsAI && pos.whiteToMove != humanWhite) scheduleAi();
    }

    private void undo() {
        cancelAi();
        gameToken++;
        if (sanHistory.isEmpty()) {
            Toast.makeText(this, t("حرکتی برای برگشت نیست", "Nothing to undo"), Toast.LENGTH_SHORT).show();
            return;
        }
        // Against the AI one user action = two plies; undo the AI reply and the user move.
        int plies = (vsAI && pos.whiteToMove == humanWhite) ? 2 : 1;
        plies = Math.min(plies, sanHistory.size());
        for (int i = 0; i < plies; i++) {
            sanHistory.remove(sanHistory.size() - 1);
            fenHistory.remove(fenHistory.size() - 1);
        }
        rebuildFromHistory();
        finished = false; selected = -1; hints = new int[0];
        recomputeLastMove();
        pushRendererState(); refresh(); saveGame(); startClock();
        if (vsAI && pos.whiteToMove != humanWhite) scheduleAi();
    }

    /** Rebuild the live position from the stored start FEN and SAN list.
     *  This restores FEN, turn, hash history and repetition state consistently. */
    private boolean rebuildFromHistory() {
        try {
            pos.fromFen(startFen);
            fenHistory.clear();
            fenHistory.add(startFen);
            for (String san : sanHistory) {
                Move m = pos.findBySan(san);
                if (m == null) return false;
                pos.makeMove(m);
                fenHistory.add(pos.toFen());
            }
            return true;
        } catch (Exception e) { return false; }
    }
    private void recomputeLastMove() {
        lastFrom = lastTo = -1;
        if (fenHistory.size() >= 2) {
            Position prev = new Position();
            prev.fromFen(fenHistory.get(fenHistory.size() - 2));
            for (int s = 0; s < 128 && lastFrom < 0; s++) {
                if (Position.valid(s) && prev.board[s] != 0 && prev.board[s] != pos.board[s]) lastFrom = s;
            }
            if (lastFrom >= 0) {
                for (int s = 0; s < 128; s++) {
                    if (Position.valid(s) && prev.board[s] == 0 && pos.board[s] != 0) { lastTo = s; break; }
                }
            }
        }
    }

    private void saveGame() {
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < sanHistory.size(); i++) {
            if (i > 0) joined.append(' ');
            joined.append(sanHistory.get(i));
        }
        getPrefs().edit().putString("saved_fen", pos.toFen())
            .putString("saved_start_fen", startFen)
            .putString("saved_san", joined.toString())
            .putBoolean("saved_vsAI", vsAI).putBoolean("saved_humanWhite", humanWhite)
            .putLong("white_time", whiteTime).putLong("black_time", blackTime)
            .putBoolean("saved_finished", finished).apply();
    }
    private void loadGame() {
        try {
            cancelAi();
            gameToken++;
            vsAI = getPrefs().getBoolean("saved_vsAI", true);
            humanWhite = getPrefs().getBoolean("saved_humanWhite", true);
            startFen = getPrefs().getString("saved_start_fen", new Position().toFen());
            sanHistory.clear(); fenHistory.clear();
            String san = getPrefs().getString("saved_san", "");
            if (!san.trim().isEmpty()) for (String token : san.split(" ")) if (token.length() > 0) sanHistory.add(token);
            if (!rebuildFromHistory()) throw new IllegalArgumentException("bad SAN history");
            finished = getPrefs().getBoolean("saved_finished", false)
                    || pos.result() != Position.Result.ONGOING;
            selected = -1; hints = new int[0]; lastFrom = lastTo = -1;
            recomputeLastMove();
            whiteTime = getPrefs().getLong("white_time", clockMinutes * 60000L);
            blackTime = getPrefs().getLong("black_time", clockMinutes * 60000L);
            startClock();
            pushRendererState(); refresh();
            if (!finished && vsAI && pos.whiteToMove != humanWhite) scheduleAi();
        } catch (Exception e) {
            Toast.makeText(this, t("ذخیره معتبر نیست", "Invalid saved game"), Toast.LENGTH_SHORT).show();
            resetGame(vsAI, humanWhite);
        }
    }

    private void showMainMenu() {
        String[] items = lang == 0
            ? new String[]{"بازی جدید", "بازی با هوش مصنوعی", "دو نفره", "انتخاب رنگ", "ذخیره و ادامه", "PGN و تاریخچه", "آموزش قوانین", "خروج"}
            : new String[]{"New game", "Play vs AI", "Two players", "Choose side", "Save / Resume", "PGN & history", "Rules tutorial", "Exit"};
        new AlertDialog.Builder(this).setTitle(t("منو", "Menu")).setItems(items, (d, which) -> {
            switch (which) {
                case 0: showNewGameOptions(); break;
                case 1: showLevelDialog(); break;
                case 2: resetGame(false, true); break;
                case 3: chooseSide(); break;
                case 4: showSaveMenu(); break;
                case 5: showMoves(); break;
                case 6: showTutorial(); break;
                case 7: finish(); break;
            }
        }).show();
    }

    private void showNewGameOptions() {
        String[] items = lang == 0
            ? new String[]{"سفید در برابر هوش مصنوعی", "سیاه در برابر هوش مصنوعی", "دو نفره روی گوشی"}
            : new String[]{"White vs AI", "Black vs AI", "Two players on device"};
        new AlertDialog.Builder(this).setTitle(t("بازی جدید", "New game")).setItems(items, (d, w) -> {
            if (w == 0) resetGame(true, true);
            else if (w == 1) resetGame(true, false);
            else resetGame(false, true);
        }).show();
    }

    private void chooseSide() {
        String[] items = lang == 0 ? new String[]{"بازی با سفید", "بازی با سیاه", "دو نفره"} : new String[]{"Play White", "Play Black", "Two players"};
        new AlertDialog.Builder(this).setTitle(t("انتخاب رنگ", "Choose side")).setItems(items, (d, w) -> {
            if (w == 2) resetGame(false, true);
            else resetGame(true, w == 0);
        }).show();
    }

    private void showLevelDialog() {
        String[] names = lang == 0 ? AiEngine.LEVEL_NAMES_FA : AiEngine.LEVEL_NAMES_EN;
        new AlertDialog.Builder(this).setTitle(t("سطح هوش مصنوعی", "AI level")).setSingleChoiceItems(names, level, (d, w) -> {
            level = w; saveSettings(); d.dismiss(); refresh();
        }).show();
    }

    private void showSaveMenu() {
        String[] items = lang == 0 ? new String[]{"ذخیره بازی فعلی", "ادامه بازی ذخیرهشده", "شروع مجدد"} : new String[]{"Save current game", "Resume saved game", "Restart"};
        new AlertDialog.Builder(this).setItems(items, (d, w) -> {
            if (w == 0) { saveGame(); toast(t("بازی ذخیره شد", "Game saved")); }
            else if (w == 1) loadGame();
            else resetGame(vsAI, humanWhite);
        }).show();
    }

    private void showMoves() {
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setTextSize(13); tv.setTextColor(Color.WHITE); tv.setPadding(16, 12, 16, 12);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sanHistory.size(); i++) {
            if (i % 2 == 0) sb.append((i / 2 + 1)).append(". ");
            sb.append(sanHistory.get(i)).append(' ');
        }
        tv.setText(sb.length() == 0 ? t("هنوز حرکتی انجام نشده است", "No moves yet") : sb.toString());
        sv.addView(tv);
        String[] actions = lang == 0 ? new String[]{"صادرات PGN", "واردات PGN", "پاک کردن تاریخچه", "بستن"} : new String[]{"Export PGN", "Import PGN", "Clear history", "Close"};
        new AlertDialog.Builder(this).setTitle(t("تاریخچه حرکتها", "Move history")).setView(sv)
            .setItems(actions, (d, w) -> {
                if (w == 0) showPgnText(buildPgn());
                else if (w == 1) showPgnImport();
                else if (w == 2) { d.dismiss(); resetGame(vsAI, humanWhite); }
                else d.dismiss();
            }).show();
    }

    private String buildPgn() {
        StringBuilder p = new StringBuilder();
        p.append("[Event \"Royal Chess 3D\"]\n[Site \"Offline\"]\n[Date \"2026.12.05\"]\n");
        p.append("[White \"").append(vsAI ? (humanWhite ? "Human" : AiEngine.LEVEL_NAMES_EN[level]) : "Player 1").append("\"]\n");
        p.append("[Black \"").append(vsAI ? (humanWhite ? AiEngine.LEVEL_NAMES_EN[level] : "Human") : "Player 2").append("\"]\n\n");
        for (int i = 0; i < sanHistory.size(); i++) {
            if (i % 2 == 0) p.append((i / 2 + 1)).append(". ");
            p.append(sanHistory.get(i)).append(' ');
        }
        return p.toString().trim();
    }

    private void showPgnText(String text) {
        EditText et = new EditText(this);
        et.setText(text); et.setTextSize(12);
        ScrollView sv = new ScrollView(this); sv.addView(et);
        new AlertDialog.Builder(this).setTitle("PGN").setView(sv)
            .setPositiveButton(t("بستن", "Close"), null).show();
    }

    private void showPgnImport() {
        EditText et = new EditText(this);
        et.setHint("1. e4 e5 2. Nf3 ...");
        new AlertDialog.Builder(this).setTitle(t("واردات PGN", "Import PGN"))
            .setMessage(t("حرکات را با فرمت SAN وارد کنید", "Enter moves in SAN notation"))
            .setView(et)
            .setPositiveButton(t("بارگذاری", "Load"), (d, w) -> {
                try {
                    // Validate everything on a throwaway board first. The live game
                    // is not touched unless every single token is legal.
                    String raw = et.getText().toString().replaceAll("\\[[^]]*]", " ");
                    Position trial = new Position();
                    List<String> parsed = new ArrayList<>();
                    for (String token : raw.split("\\s+")) {
                        if (token.matches("\\d+\\.|\\d+\\.\\.\\.|\\.\\.\\.")) continue;
                        if (token.equals("*") || token.equals("1-0") || token.equals("0-1")
                                || token.equals("1/2-1/2") || token.equals("{") || token.equals("}")) continue;
                        if (token.startsWith("$")) continue; // NAG
                        Move m = trial.findBySan(token);
                        if (m == null) throw new IllegalArgumentException("bad SAN: " + token);
                        parsed.add(trial.toSan(m));
                        trial.makeMove(m);
                    }
                    cancelAi();
                    gameToken++;
                    startFen = new Position().toFen();
                    sanHistory.clear(); sanHistory.addAll(parsed);
                    rebuildFromHistory();
                    finished = pos.result() != Position.Result.ONGOING;
                    lastFrom = lastTo = -1; selected = -1; hints = new int[0];
                    recomputeLastMove();
                    whiteTime = blackTime = clockMinutes * 60000L;
                    startClock();
                    pushRendererState(); refresh(); saveGame();
                    toast(t("تعداد حرکت واردشده: ", "Moves imported: ") + parsed.size());
                    if (!finished && vsAI && pos.whiteToMove != humanWhite) scheduleAi();
                } catch (Exception ex) {
                    toast(t("PGN معتبر نیست؛ بازی فعلی تغییری نکرد", "Invalid PGN; current game unchanged"));
                }
            }).setNegativeButton(t("لغو", "Cancel"), null).show();
    }

    private void showSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) settingsDialog.dismiss();
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(12, 8, 12, 8);
        box.addView(settingRow(t("زبان", "Language"), lang == 0 ? "فارسی" : "English", v -> {
            lang = 1 - lang; saveSettings(); refresh(); showSettings();
        }));
        box.addView(settingRow(t("سطح هوش مصنوعی", "AI level"),
                lang == 0 ? AiEngine.LEVEL_NAMES_FA[level] : AiEngine.LEVEL_NAMES_EN[level], v -> showLevelDialog()));
        box.addView(settingRow(t("تم صفحه", "Board theme"),
                lang == 0 ? new String[]{"چوب", "مرمر", "نئون"}[theme] : new String[]{"Wood", "Marble", "Neon"}[theme], v -> {
            theme = (theme + 1) % 3; saveSettings(); renderer.setOptions(theme, pieceSet, quality, shadowsOn); glView.requestRender(); showSettings();
        }));
        box.addView(settingRow(t("مهرهها", "Piece set"),
                lang == 0 ? new String[]{"عاج و چوب", "مرمر و اوبسیدین", "طلایی"}[pieceSet] : new String[]{"Ivory", "Pearl", "Golden"}[pieceSet], v -> {
            pieceSet = (pieceSet + 1) % 3; saveSettings(); renderer.setOptions(theme, pieceSet, quality, shadowsOn); glView.requestRender(); showSettings();
        }));
        box.addView(settingRow(t("کیفیت گرافیک", "Graphics quality"), quality == 0 ? t("کم", "Low") : t("بالا", "High"), v -> {
            quality = 1 - quality; saveSettings(); renderer.setOptions(theme, pieceSet, quality, shadowsOn); glView.requestRender(); showSettings();
        }));
        box.addView(settingRow(t("سایهها", "Shadows"), shadowsOn ? t("روشن", "On") : t("خاموش", "Off"), v -> {
            shadowsOn = !shadowsOn; saveSettings(); renderer.setOptions(theme, pieceSet, quality, shadowsOn); glView.requestRender(); showSettings();
        }));
        box.addView(settingRow(t("صدا", "Sound"), soundOn ? t("روشن", "On") : t("خاموش", "Off"), v -> {
            soundOn = !soundOn; saveSettings(); showSettings();
        }));
        box.addView(settingRow(t("نمایش خانههای مجاز", "Legal move hints"), hintsOn ? t("روشن", "On") : t("خاموش", "Off"), v -> {
            hintsOn = !hintsOn; saveSettings(); pushRendererState(); showSettings();
        }));
        box.addView(settingRow(t("ساعت شطرنج", "Chess clock"), clockOn ? clockMinutes + t(" دقیقه", " min") : t("خاموش", "Off"), v -> {
            if (clockOn) { clockOn = false; stopClock(); }
            else {
                clockOn = true;
                int[] choices = {3, 5, 10, 15};
                int next = 0;
                for (int i = 0; i < choices.length; i++) if (choices[i] == clockMinutes) next = (i + 1) % choices.length;
                clockMinutes = choices[next];
                whiteTime = blackTime = clockMinutes * 60000L;
                lastTick = SystemClock.elapsedRealtime();
                startClock();
            }
            saveSettings(); updateClockText(); showSettings();
        }));
        box.addView(settingRow(t("نمای دوربین", "Camera view"), t("بالا / سهربع / نزدیک", "Top / 3-4 / Close"), v -> { cycleView(); }));
        sv.addView(box);
        settingsDialog = new AlertDialog.Builder(this).setTitle(t("تنظیمات", "Settings")).setView(sv)
            .setPositiveButton(t("بستن", "Close"), null).show();
    }

    private Button settingRow(String label, String value, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label + ": " + value);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private void cycleView() {
        viewIndex = (viewIndex + 1) % 3;
        renderer.setView(viewIndex);
        glView.requestRender();
    }
    private int viewIndex = 1;

    private void showTutorial() {
        String s = lang == 0
            ? "شطرنج با دو بازیکن یا هوش مصنوعی آفلاین.\n\n• مهره را لمس کنید تا خانههای مجاز نمایش داده شوند.\n• انگشت خود را برای چرخش دوربین بکشید و با دو انگشت زوم کنید.\n• قلعه رفتن، آنپاسان، ترفیع، کیش، مات و پات مطابق قوانین استاندارد پیاده شدهاند.\n• از منو می توانید سطح هوش مصنوعی، تم، صدا و ساعت را تنظیم کنید.\n• بازی به طور خودکار ذخیره میشود."
            : "Play two-player or vs a fully offline AI.\n\n• Tap a piece to see legal moves.\n• Drag to orbit the camera, pinch to zoom.\n• Castling, en passant, promotion, check, mate and stalemate follow standard rules.\n• Use Menu for AI level, theme, sound and clock.\n• Games are saved automatically.";
        new AlertDialog.Builder(this).setTitle(t("آموزش و قوانین", "Rules & tutorial"))
            .setMessage(s)
            .setPositiveButton(t("متوجه شدم", "Got it"), (d, w) -> getPrefs().edit().putBoolean("tutorial_seen", true).apply())
            .show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** Exactly one clock loop exists: remove any pending callback before (re)starting. */
    private void startClock() {
        ui.removeCallbacks(clockRunnable);
        if (!clockOn || finished) return;
        lastTick = SystemClock.elapsedRealtime();
        ui.postDelayed(clockRunnable, 1000);
    }
    private void stopClock() { ui.removeCallbacks(clockRunnable); }
    private void updateClockText() {
        if (!clockOn) { clockText.setVisibility(View.GONE); return; }
        clockText.setVisibility(View.VISIBLE);
        clockText.setText(format(whiteTime) + "   |   " + format(blackTime));
    }
    private static String format(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    @Override protected void onPause() {
        super.onPause();
        stopClock();
        saveGame();
        if (glView != null) glView.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (glView != null) glView.onResume();
        if (clockOn) startClock();
    }
    @Override protected void onDestroy() {
        stopClock();
        cancelAi();
        if (soundPool != null) { try { soundPool.release(); } catch (Throwable ignored) {} }
        super.onDestroy();
    }
}
