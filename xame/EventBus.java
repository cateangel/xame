package xame;


import java.lang.invoke.MethodHandles;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;


public class EventBus implements IEventBus {
    private static class LambdaFactoryInfo {
        public final String packagePrefix;
        public final LambdaListener.Factory factory;

        public LambdaFactoryInfo(String packagePrefix, LambdaListener.Factory factory) {
            this.packagePrefix = packagePrefix;
            this.factory = factory;
        }
    }

    private final ClassValue<ListenerArray> channels = new ClassValue<>() {
        @Override
        protected ListenerArray computeValue(Class<?> type) {
            return new ListenerArray();
        }
    };

    private final Map<Object, List<IListener>> listenerCache = new ConcurrentHashMap<>();
    private final Map<Class<?>, List<IListener>> staticListenerCache = new ConcurrentHashMap<>();

    private final List<LambdaFactoryInfo> lambdaFactoryInfos = new ArrayList<>();

    public EventBus() {
        registerLambdaFactory("", EventBus::createLookup);
    }

    private static MethodHandles.Lookup createLookup(Method lookupInMethod, Class<?> klass)
            throws InvocationTargetException, IllegalAccessException {
        return (MethodHandles.Lookup) lookupInMethod.invoke(null, klass, MethodHandles.lookup());
    }

    @Override
    public void registerLambdaFactory(String packagePrefix, LambdaListener.Factory factory) {
        synchronized (lambdaFactoryInfos) {
            lambdaFactoryInfos.add(new LambdaFactoryInfo(packagePrefix, factory));
        }
    }

    @Override
    public <T> T post(T event) {
        IListener[] listeners = channels.get(event.getClass()).get();

        for (int i = 0; i < listeners.length; i++) listeners[i].call(event);

        return event;
    }

    @Override
    public <T extends ICancellable> T post(T event) {
        IListener[] listeners = channels.get(event.getClass()).get();

        if (listeners.length > 0) {
            event.setCancelled(false);

            for (int i = 0; i < listeners.length; i++) {
                listeners[i].call(event);
                if (event.isCancelled()) break;
            }
        }

        return event;
    }

    @Override
    public void subscribe(Object object) {
        subscribe(getListeners(object.getClass(), object), false);
    }

    @Override
    public void subscribe(Class<?> klass) {
        subscribe(getListeners(klass, null), true);
    }

    @Override
    public void subscribe(IListener listener) {
        subscribe(listener, false);
    }

    private void subscribe(List<IListener> listeners, boolean onlyStatic) {
        for (IListener listener : listeners) subscribe(listener, onlyStatic);
    }

    private void subscribe(IListener listener, boolean onlyStatic) {
        if (onlyStatic && !listener.isStatic()) return;
        channels.get(listener.getTarget()).add(listener);
    }

    @Override
    public void unsubscribe(Object object) {
        unsubscribe(getListeners(object.getClass(), object), false);
    }

    @Override
    public void unsubscribe(Class<?> klass) {
        unsubscribe(getListeners(klass, null), true);
    }

    @Override
    public void unsubscribe(IListener listener) {
        unsubscribe(listener, false);
    }

    private void unsubscribe(List<IListener> listeners, boolean staticOnly) {
        for (IListener listener : listeners) unsubscribe(listener, staticOnly);
    }

    private void unsubscribe(IListener listener, boolean staticOnly) {
        if (staticOnly && !listener.isStatic()) return;
        channels.get(listener.getTarget()).remove(listener);
    }

    private List<IListener> getListeners(Class<?> klass, Object object) {
        Function<Object, List<IListener>> func = o -> {
            List<IListener> listeners = new ArrayList<>();

            getListeners(listeners, klass, object);

            return listeners;
        };

        if (object == null) return staticListenerCache.computeIfAbsent(klass, func);


        for (Object key : listenerCache.keySet()) {
            if (key == object) return listenerCache.get(object);
        }

        List<IListener> listeners = func.apply(object);
        listenerCache.put(object, listeners);
        return listeners;
    }

    private void getListeners(List<IListener> listeners, Class<?> klass, Object object) {
        for (Method method : klass.getDeclaredMethods()) {
            if (isValid(method)) {
                listeners.add(new LambdaListener(getLambdaFactory(klass), klass, object, method));
            }
        }

        if (klass.getSuperclass() != null) getListeners(listeners, klass.getSuperclass(), object);
    }

    private boolean isValid(Method method) {
        if (!method.isAnnotationPresent(EventHandler.class)) return false;
        if (method.getReturnType() != void.class) return false;
        if (method.getParameterCount() != 1) return false;

        return !method.getParameters()[0].getType().isPrimitive();
    }

    private LambdaListener.Factory getLambdaFactory(Class<?> klass) {
        LambdaFactoryInfo best = null;

        synchronized (lambdaFactoryInfos) {
            for (LambdaFactoryInfo info : lambdaFactoryInfos) {
                if (!klass.getName().startsWith(info.packagePrefix)) continue;
                if (best == null || info.packagePrefix.length() > best.packagePrefix.length()) best = info;
            }
        }

        if (best == null) throw new NoLambdaFactoryException(klass);
        return best.factory;
    }
}
