package xame;


public interface IListener {

    void call(Object event);


    Class<?> getTarget();


    int getPriority();


    boolean isStatic();
}
