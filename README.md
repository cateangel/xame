# xame

Superfast synchronous event bus. JDK-only, no dependencies, no Minecraft coupling. Java 9+.

Java package: `xame`.

## Layout

```
xame/
  EventBus.java                bus implementation, ClassValue-based dispatch
  IEventBus.java               public interface
  ListenerArray.java           immutable priority-sorted listener snapshot
  Event.java                   base event, carries `cancelled`
  ICancellable.java            cancellation contract
  EventHandler.java            method annotation
  EventPriority.java           HIGHEST 200, HIGH 100, MEDIUM 0, LOW -100, LOWEST -200
  IListener.java               internal listener abstraction
  LambdaListener.java          reflection + MethodHandles/LambdaMetafactory binding
  NoLambdaFactoryException.java
```

## Integrate

1. Copy the sources into `src/main/java/xame/` (or add the directory to the source path).
2. Create a bus:

```java
EventBus bus = new EventBus();
```

The constructor registers a default `LambdaListener.Factory` (package prefix `""`), so no manual init is required.

Multiple buses are isolated: listener storage is per `EventBus` instance.

## Quick start

```java
import xame.Event;
import xame.EventBus;
import xame.EventHandler;
import xame.EventPriority;

public class MyEvent extends Event {
    public final int value;
    public MyEvent(int value) { this.value = value; }
}

public class MyListener {
    @EventHandler(priority = EventPriority.HIGH)
    public void onMyEvent(MyEvent event) {
        event.cancel();
    }
}

EventBus bus = new EventBus();
MyListener listener = new MyListener();

bus.subscribe(listener);
MyEvent event = bus.post(new MyEvent(42));
bus.unsubscribe(listener);

if (event.isCancelled()) { /* ... */ }
```

## API

```java
public interface IEventBus {
    void registerLambdaFactory(String packagePrefix, LambdaListener.Factory factory);
    <T> T post(T event);
    <T extends ICancellable> T post(T event);
    void subscribe(Object object);
    void subscribe(Class<?> klass);
    void subscribe(IListener listener);
    void unsubscribe(Object object);
    void unsubscribe(Class<?> klass);
    void unsubscribe(IListener listener);
}

public class Event {
    public boolean isCancelled();
    public void cancel();
}
```

## Dispatch model

- Dispatch key is `event.getClass()` — exact runtime class, not `isAssignableFrom`. A handler declared for `ParentEvent` does not receive `ChildEvent` instances.
- `post(T event)` invokes every listener registered for `event.getClass()` and does not stop on cancellation.
- `post(T extends ICancellable event)` resets `cancelled = false`, then stops iterating immediately after a listener cancels.
- `post` returns the same event instance.
- Order: priority descending; equal priorities in subscription order.
- `subscribe(Object)` scans the object's runtime class and all superclasses (`getDeclaredMethods`, private included) for `@EventHandler` methods.
- `subscribe(Class<?>)` registers only `static` handlers.
- Handler requirements: annotated with `@EventHandler`, `void` return, exactly one non-primitive parameter. The parameter type is the dispatch key.
- Re-subscribing the same listener instance is idempotent (identity-based dedupe).
- `unsubscribe(Object)` removes exactly the listeners created for that object identity.

## Threading

- `post` is lock-free: one `ClassValue` lookup, one volatile array read, then a plain array loop.
- `subscribe`/`unsubscribe` rebuild and publish a new array under a per-channel lock.
- Safe to call `post` from multiple threads concurrently; safe to subscribe/unsubscribe while other threads post.
- Handler bodies run on the posting thread, in posting order. Exceptions propagate to the caller.

## Cost

- `post`: O(1) channel lookup + O(k) listener calls, zero allocations.
- `subscribe`/`unsubscribe`: reflection (`getDeclaredMethods`, `LambdaMetafactory`) once per class/object, then O(n) array copy per change. Do not call per frame.
- Memory: listener arrays are dropped on `unsubscribe`. The object→listener cache holds strong references for the lifetime of the bus; subscribe long-lived objects, not per-frame ones.

## Pitfalls

- Subscribing an object caches its handlers by identity. Adding/removing `@EventHandler` methods at runtime is not supported.
- A disabled subsystem must be `unsubscribe`d, otherwise its handlers keep running.
- Event inheritance does not cascade. To share handling, declare a handler per concrete event class.
- `Event` is not `ICancellable`; `Event` subclasses use the non-short-circuiting `post` overload unless they implement `ICancellable`.
- Custom factories are selected by longest matching package prefix; register one only if the default reflection path is unusable.

## Benchmarks

JDK 21, 20M posts, single thread:

| listeners | ConcurrentHashMap + CopyOnWriteArrayList | this bus |
|---|---|---|
| 0 | 1.68 ns | 1.05 ns |
| 5 | 16.6 ns | 16.3 ns |
| 29 | 170–200 ns | 170–230 ns |

At high listener counts the cost is dominated by handler bodies, not dispatch. The measurable gain is on frequent, light events: no iterator allocation and no map lookup per post.

## Rename package

Replace `package xame;` and `import xame.` project-wide if a different package name is required.
