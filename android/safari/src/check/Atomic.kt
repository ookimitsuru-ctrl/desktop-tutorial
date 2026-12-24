package java.util.concurrent.atomic

class AtomicInteger(private var v: Int) { fun get() = v; fun set(x: Int) { v = x }; fun incrementAndGet() = ++v; fun addAndGet(d: Int): Int { v += d; return v } }
class AtomicReference<T>(private var v: T) { fun get() = v; fun set(x: T) { v = x }; fun compareAndSet(a: T, b: T): Boolean { if (v !== a) return false; v = b; return true } }
