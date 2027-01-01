package android.view;

public interface WindowManagerPolicy {
    public interface WindowManagerFuncs {
        void shutdown(boolean confirm);
        void rebootSafeMode(boolean confirm);
    }
}
