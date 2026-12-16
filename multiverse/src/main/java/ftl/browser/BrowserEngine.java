package ftl.browser;

import ftl.android.AndroidHost;
import mv.xyz.znix.xftl.game.MainGame;
import mv.xyz.znix.xftl.rendering.Graphics;
import mv.xyz.znix.xftl.rendering.ShaderProgramme;
import mv.xyz.znix.xftl.sys.GameContainer;

/**
 * The engine driver on Android: the same start / step / render / input entry points as the browser build's
 * BrowserEngine (which the page calls through TeaVM exports), called here by the app's GL thread. Browser-only test
 * probes are not part of the Android build.
 */
public final class BrowserEngine {
    private BrowserEngine() {
    }

    public static void openOriginalGamePromotion() {
        AndroidHost.get().openUrl("https://store.steampowered.com/app/590380/Into_the_Breach/");
    }

    /** The native Fullscreen option: the app is always fullscreen; the host decides what a toggle means. */
    public static boolean isFullscreen() { return AndroidHost.get().isFullscreen(); }

    public static void toggleFullscreen() { AndroidHost.get().toggleFullscreen(); }

    /** A haptic tick of the touch HUD (TouchHaptics): count ticks of one kind, played by the app. */
    public static void haptic(int kind, int count) { AndroidHost.get().haptic(kind, count); }

    private static MainGame game;
    private static final Container container = new Container();
    private static Graphics graphics;

    public static void start(boolean ae, String run, String profile, String settings) throws Exception {
        BrowserDebug.tick = 0;
        if (game != null) game.shutdown();
        container.input.removeAllListeners();
        container.input.reset();
        BrowserFiles.enableAE = ae;
        long t0 = System.nanoTime();
        BrowserFiles.hydrate(run, profile);
        BrowserFiles.hydrateSettings(settings);
        long t1 = System.nanoTime();
        mv.xyz.znix.xftl.hs.HS.init();
        long t2 = System.nanoTime();
        graphics = new Graphics();
        graphics.markCurrentImageTransformSource();
        ShaderProgramme.getSHADER_SCREEN_SIZE().set(1280, 720);
        game = new MainGame(new MainGame.CommandLineArgs());
        long t3 = System.nanoTime();
        game.init(container);
        long t4 = System.nanoTime();
        // Hyperspace starts its Lua state at start-up (Global.cpp:138), scripts or not (the console's LUA on plain Hyperspace)
        if (mv.xyz.znix.xftl.hs.HS.active || !mv.xyz.znix.xftl.hs.HS.scripts.isEmpty()) mv.xyz.znix.xftl.hs.lua.HsLua.startForSession(game, graphics);
        long t5 = System.nanoTime();
        android.util.Log.i("FTL-MV-Load", "Engine start: saves " + (t1-t0)/1000000 + " ms, Hyperspace " + (t2-t1)/1000000
            + " ms, game " + (t3-t2)/1000000 + " ms, init " + (t4-t3)/1000000 + " ms, Lua " + (t5-t4)/1000000 + " ms");
    }

    /** Hyperspace's start-up error boxes of this start (HS.errorBoxes): the app shows each before the first frame. */
    public static java.util.List<String> hsErrorBoxes() { return mv.xyz.znix.xftl.hs.HS.errorBoxes; }

    /** A frame advances at most half a speed unit, 1/32 s: a slower frame slows the game down, as in the original. */
    static final float MAX_STEP = 1f / 32f;

    public static void step(float dt) throws Exception {
        boolean hs = mv.xyz.znix.xftl.hs.HS.luaActive && dt > 0;
        mv.xyz.znix.xftl.hs.ship.AugmentAnswers.newFrame();
        // the console's SPEED sets speedLevel in any run (CFPS::OnLoop)
        float step = hs || dt > 0 && mv.xyz.znix.xftl.hs.lua.LuaFps.speedLevel != 0 ? mv.xyz.znix.xftl.hs.lua.LuaFps.onLoop(dt) : Math.min(dt, MAX_STEP);
        if (hs) mv.xyz.znix.xftl.hs.lua.LuaAdaptersWP7Ui.frame(step);
        game.update(container, step);
        if (hs) mv.xyz.znix.xftl.hs.lua.LuaEvents.onTick();
        if (dt > 0) BrowserDebug.tick++;
        container.input.clearInputPressedRecord();
        // A tap's release comes a step after its press (TouchRouter), so the game sees both.
        boolean followUp = mv.xyz.znix.xftl.game.TouchRouter.INSTANCE.afterStep();
        // A press can open or close the other display's page before Android sends UP.
        // Complete that press here so the first tap on the new page gets its own down edge.
        if (pressedDeckPage >= 0 && deckPage() != pressedDeckPage) {
            pressedDeckPage = -1;
            Input in = container.input;
            if (in.buttons.contains(0)) {
                mouse(in.x,in.y,2,0);
                followUp = true;
            }
        }
        if (followUp) step(0f);
    }

    public static void render() throws Exception { game.render(container, graphics); }

    private static boolean touchCanvas() {
        if (!mv.xyz.znix.xftl.game.TouchMode.enabled || game == null) return false;
        MainGame.GameState state = game.getCurrentState();
        return state instanceof mv.xyz.znix.xftl.game.InGameState || state instanceof mv.xyz.znix.xftl.game.MainMenuState
            || state instanceof mv.xyz.znix.xftl.game.SettingsMenuState || state instanceof mv.xyz.znix.xftl.hangar.SelectShipState
            || state instanceof mv.xyz.znix.xftl.game.CreditsState;
    }

    /** The size of the frame the current screen draws: the touch flight canvas, else 1280×720. */
    public static int canvasWidth() { return touchCanvas() ? mv.xyz.znix.xftl.game.TouchMode.canvasW : 1280; }

    public static int canvasHeight() { return touchCanvas() ? mv.xyz.znix.xftl.game.TouchMode.HUD_H : 720; }

    static Graphics diagnosticGraphics() { return graphics; }

    static void diagnosticMouse(int x, int y, int type, int button) { mouse(x, y, type, button); }

    /** A finger in the current canvas's units: action 1 down, 2 move, 3 up, 4 cancel; time in milliseconds. */
    public static void touch(int action, int id, int x, int y, long time) {
        if (game != null) mv.xyz.znix.xftl.game.TouchRouter.INSTANCE.touch(game, action, id, x, y, time, BrowserEngine::mouse);
    }

    public static void renderFrame(float dt) throws Exception {
        if (game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state) state.setRenderingDeltaTime(dt);
        else if (game.getCurrentState() instanceof mv.xyz.znix.xftl.game.SettingsMenuState state) state.prepareBrowserRender(dt);
        render();
    }

    public static void pause() { if (game != null) game.autoPauseIfInFlight(); }

    public static String hsCapabilityReport() { return mv.xyz.znix.xftl.hs.HS.capabilityReport(); }

    public static String hsProfile(boolean reset) { return mv.xyz.znix.xftl.hs.lua.HsLua.profileJson(reset); }

    public static void focusChanged(boolean focused) { if (game != null) game.setBrowserFocus(focused); }

    public static void resetInput() {
        pressedDeckPage = -1;
        if (game != null && game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state) state.getShipUI().cancelDrag();
        container.input.reset();
    }

    public static void shutdown() {
        if (mv.xyz.znix.xftl.hs.HS.luaActive) mv.xyz.znix.xftl.hs.lua.HsLua.shutdown();
        if (game != null) {
            game.shutdown();
            game = null;
        }
        container.input.removeAllListeners();
        container.input.reset();
    }

    public static boolean running() { return game != null; }

    public static android.graphics.Rect thorHull() {
        if (game == null || !(game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state)
                || state.getShipUI().isWindowOpen() || state.getEnemyShipUI() == null) return null;
        return state.getEnemyShipUI().getDeckBounds();
    }

    private static int pressedDeckPage = -1;

    public static void deckInput(int action,int x,int y,boolean hull) {
        mouse(x,y,0,0);
        if (hull && game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state) {
            state.getShipUI().deckAim(action,x,y);
        } else if (action==1) {
            pressedDeckPage=deckPage();
            mouse(x,y,1,0);
        } else if (action>=3 && pressedDeckPage>=0) {
            pressedDeckPage=-1;
            if (action == 4) mouse(-10000,-10000,0,0);
            mouse(action == 4 ? -10000 : x,action == 4 ? -10000 : y,2,0);
            // A finger leaves nothing hovered: the tapped weapon's or system's tooltip stayed over the ship until the
            // cursor moved (Claude, 2026-12-16). Not at once: buttons act on what is hovered in the update after the
            // release. The stick cursor keeps its own position.
            tapEnded = action == 3;
        }
    }
    private static boolean tapEnded;

    /** After the frame's updates: a finger lifted during them takes the in-game hover with it. */
    public static void endTap() {
        if (!tapEnded) return;
        tapEnded = false;
        if (game != null && game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState) mouse(-10000,-10000,0,0);
    }
    public static android.graphics.Rect deckWindow() {
        return game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state ? state.getShipUI().deckWindow() : null;
    }
    public static int deckPage() {
        if (game == null) return 0;
        if (game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState s)
            return s.getShipUI().isWindowOpen() || s.isDebugConsoleVisible() || (s.getEnemy()==null && s.getShipUI().getPowerPopupOpen()) ? 3 : s.getEnemy()==null ? 1 : 2;
        if (game.getCurrentState() instanceof mv.xyz.znix.xftl.hangar.SelectShipState) return 4;
        if (game.getCurrentState() instanceof mv.xyz.znix.xftl.game.MainMenuState || game.getCurrentState() instanceof mv.xyz.znix.xftl.game.LanguageSelectState || game.getCurrentState() instanceof mv.xyz.znix.xftl.game.SettingsMenuState || game.getCurrentState() instanceof mv.xyz.znix.xftl.game.CreditsState) return 5;
        return 0;
    }
    public static boolean inFlight() { return game.isInFlight(); }

    /** The launcher's "Enable debug console" switch (docs/CONSOLE.md): the console opens on ` and \ in every mode. */
    public static void consoleConfig(boolean enabled) { mv.xyz.znix.xftl.devutil.ConsoleGate.setting = enabled; }

    /** The >_ button: closes the debug console when it is open (as Back does), opens it otherwise. */
    public static void consoleToggle() {
        if (game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state) {
            if (state.isDebugConsoleVisible()) state.cancelMenu(); else state.openDebugConsole();
        }
    }

    public static void save() {
        if (game == null) return;
        if (game.isTutorialRunning()) {
            BrowserDebug.record("persistence", "save.ignored", "{\"kind\":\"run-profile\",\"reason\":\"tutorial\"}");
            return;
        }
        game.writeRunSave();
        BrowserFiles.setProfile(BrowserXml.write(game.getProfile().save()));
    }

    public static String runSave() { return BrowserFiles.getRun(); }

    /** What a save made now keeps: "run", "ended" (only the profile), "tutorial" (never saved) or "profile". */
    public static String saveKind() {
        if (game == null) return "profile";
        if (game.isTutorialRunning()) return "tutorial";
        if (game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state) return state.browserRunEnded ? "ended" : "run";
        return "profile";
    }

    /** Completes what a save cannot hold (a jump in progress) so the next save() is a consistent point. */
    public static boolean saveSettle() {
        return game != null && game.getCurrentState() instanceof mv.xyz.znix.xftl.game.InGameState state
            && !game.isTutorialRunning() && state.browserSettleForSave();
    }

    public static String profileSave() { return BrowserFiles.getProfile(); }

    public static int frameRateLimit() { return game.getProfile().getFrameRateLimit(); }

    public static void newRun(String ship, int difficulty) {
        game.startNewGame(ship, mv.xyz.znix.xftl.game.Difficulty.values()[difficulty], null);
    }

    public static void restore(String xml) { game.loadSavedGame(BrowserXml.parse(xml)); }

    public static MainGame getGame() { return game; }

    public static void debugConfig(boolean enabled) { BrowserDebug.enabled = enabled; }

    public static void menuCancel() {
        MainGame.GameState current = game.getCurrentState();
        if (current instanceof mv.xyz.znix.xftl.game.InGameState state) state.cancelMenu();
        else {
            current.keyPressed(mv.xyz.znix.xftl.sys.Input.KEY_ESCAPE, (char) 0);
            if (game.getCurrentState() == current) current.keyReleased(mv.xyz.znix.xftl.sys.Input.KEY_ESCAPE, (char) 0);
        }
    }

    public static void diagnosticProgress(String phase) {}

    public static void diagnosticCapture(String step) {}

    /** Mouse: type 0 move, 1 press, 2 release, 3 wheel; button 0 left, 1 right, 2 middle. */
    public static void mouse(int x, int y, int type, int button) {
        Input in = container.input;
        if (mv.xyz.znix.xftl.hs.HS.luaActive && mv.xyz.znix.xftl.hs.lua.LuaEvents.mouse(x, y, in.x, in.y, type, button,
            in.buttons.contains(0), in.buttons.contains(1), in.buttons.contains(2))) return;
        in.mouse(x, y, type, button);
    }

    public static void key(int key, int character, boolean down) {
        if (mv.xyz.znix.xftl.hs.HS.luaActive && mv.xyz.znix.xftl.hs.lua.LuaEvents.key(key, down)) return;
        container.input.key(key, (char) character, down);
    }

    private static final class Container implements GameContainer {
        final Input input = new Input();

        public mv.xyz.znix.xftl.sys.Input getInput() { return input; }

        public int getWidth() { return canvasWidth(); }

        public int getHeight() { return canvasHeight(); }

        public void exit() {
            BrowserEngine.save();
            AndroidHost.get().exit();
        }

        public void setCursor(mv.xyz.znix.xftl.rendering.Cursor c) { AndroidHost.get().setCursor(c == null ? null : c.getKey()); }
    }

    /** The mouse and keys, held buttons with the screen that took the press (HostInput). */
    private static final class Input extends mv.xyz.znix.xftl.sys.HostInput {
    }
}
