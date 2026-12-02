package app.lawnchair.data.drawer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import app.lawnchair.allapps.paged.DrawerOrder
import app.lawnchair.data.AppDatabase
import app.lawnchair.util.MainThreadInitializedObject
import com.android.launcher3.util.SafeCloseable
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Stores the custom order of the paged app drawer. The order is kept in memory
 * ([orderFlow]) and written to Room in the background.
 */
class DrawerOrderRepository private constructor(context: Context) : SafeCloseable {

    private val appContext = context.applicationContext
    private val dao = AppDatabase.INSTANCE.get(appContext).drawerOrderDao()

    // Single writer: loads and saves run one at a time, in order
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _orderFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val listeners = CopyOnWriteArrayList<Runnable>()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Current stored order (key -> rank). Empty until loaded. */
    val orderFlow: StateFlow<Map<String, Int>> = _orderFlow.asStateFlow()

    private val packageRemovedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Ignore updates (remove + add): only drop positions on real uninstall
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val pkg = intent.data?.schemeSpecificPart ?: return
            removePackage(pkg)
        }
    }

    init {
        scope.launch {
            val loaded = dao.getAll().associate { it.key to it.rank }
            // Don't overwrite an order saved before the load finished
            if (_orderFlow.compareAndSet(emptyMap(), loaded)) notifyListeners()
        }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_FULLY_REMOVED).apply {
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            appContext,
            packageRemovedReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Called on the main thread whenever the order changes (save, load, uninstall). */
    fun addListener(listener: Runnable) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: Runnable) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { it.run() } }
    }

    fun storedOrder(): Map<String, Int> = _orderFlow.value

    fun save(order: Map<String, Int>) {
        _orderFlow.value = order
        notifyListeners()
        scope.launch {
            dao.replaceAll(order.map { (key, rank) -> DrawerOrderEntity(key, rank) })
        }
    }

    fun removePackage(packageName: String) {
        val current = _orderFlow.value
        val updated = DrawerOrder.withoutPackage(current, packageName)
        if (updated.size != current.size) save(updated)
    }

    override fun close() {
        appContext.unregisterReceiver(packageRemovedReceiver)
    }

    companion object {
        @JvmField
        val INSTANCE = MainThreadInitializedObject { DrawerOrderRepository(it) }

        @JvmStatic
        fun getInstance(context: Context): DrawerOrderRepository = INSTANCE.get(context)
    }
}
