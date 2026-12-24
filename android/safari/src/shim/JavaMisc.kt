@file:Suppress("UNUSED_PARAMETER", "unused")
package java.util.concurrent

class ConcurrentHashMap<K, V> : HashMap<K, V>()
class ConcurrentLinkedQueue<T : Any> { private val q = ArrayDeque<T>(); fun add(v: T) { q.addLast(v) }; fun poll(): T? = q.removeFirstOrNull(); fun clear() = q.clear() }
