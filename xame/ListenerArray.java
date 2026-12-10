package xame;


final class ListenerArray {
    static final IListener[] EMPTY = new IListener[0];

    private volatile IListener[] listeners = EMPTY;

    IListener[] get() {
        return listeners;
    }

    synchronized void add(IListener listener) {
        IListener[] current = listeners;
        for (int i = 0; i < current.length; i++) {
            if (current[i] == listener) return;
        }

        IListener[] next = new IListener[current.length + 1];
        int index = 0;
        while (index < current.length && current[index].getPriority() >= listener.getPriority()) index++;

        System.arraycopy(current, 0, next, 0, index);
        next[index] = listener;
        System.arraycopy(current, index, next, index + 1, current.length - index);

        listeners = next;
    }

    synchronized void remove(IListener listener) {
        IListener[] current = listeners;
        int index = -1;

        for (int i = 0; i < current.length; i++) {
            if (current[i] == listener) {
                index = i;
                break;
            }
        }

        if (index < 0) return;
        if (current.length == 1) {
            listeners = EMPTY;
            return;
        }

        IListener[] next = new IListener[current.length - 1];
        System.arraycopy(current, 0, next, 0, index);
        System.arraycopy(current, index + 1, next, index, current.length - index - 1);

        listeners = next;
    }
}
