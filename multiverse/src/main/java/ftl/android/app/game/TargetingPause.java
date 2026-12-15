package ftl.android.app.game;

/** Tracks whether leaving targeting should restore a previously running fight. */
public final class TargetingPause {
    private enum Session { IDLE, RESTORE_RUNNING, KEEP_CURRENT }

    private Session session = Session.IDLE;

    public boolean update(boolean targeting, boolean paused) {
        if (targeting) {
            if (session != Session.IDLE) return paused;
            session = paused ? Session.KEEP_CURRENT : Session.RESTORE_RUNNING;
            return true;
        }

        boolean result = paused && !isTemporary();
        session = Session.IDLE;
        return result;
    }

    public void keepCurrentPause() {
        if (session == Session.RESTORE_RUNNING) session = Session.KEEP_CURRENT;
    }

    public boolean isTemporary() {
        return session == Session.RESTORE_RUNNING;
    }
}
