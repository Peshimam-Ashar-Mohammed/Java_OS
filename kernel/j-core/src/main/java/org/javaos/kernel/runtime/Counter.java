package org.javaos.kernel.runtime;

/**
 * Sample Java class demonstrating object allocation, constructors, instance fields,
 * static fields, and virtual method dispatch natively inside JavaOS.
 */
public class Counter {

    public static int totalCreated;

    protected int value;

    public Counter(int initial) {
        this.value = initial;
        totalCreated = totalCreated + 1;
    }

    public void increment() {
        this.value = this.value + 1;
    }

    public int getValue() {
        return this.value;
    }
}
