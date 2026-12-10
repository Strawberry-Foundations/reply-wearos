package org.strawberryfoundations.wear.reply.sync

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.strawberryfoundations.wear.reply.core.model.DbSnapshot
import org.strawberryfoundations.wear.reply.room.entities.Exercise
import org.strawberryfoundations.wear.reply.room.entities.WorkoutSession
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger

object DataSyncSender {
    fun sendDbSnapshot(
        context: Context,
        exercises: List<Exercise>,
        workoutSessions: List<WorkoutSession>,
        onResult: (Boolean) -> Unit = {}
    ) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Wearable.getNodeClient(appContext).connectedNodes
                    .addOnSuccessListener { nodes ->
                        Log.i("DataSyncSender", "Connected nodes before send: ${nodes.map { it.id + ':' + it.displayName }}")
                        nodes.forEach { node ->
                            Wearable.getMessageClient(appContext).sendMessage(
                                node.id,
                                "/sync/notify",
                                "snapshot".toByteArray()
                            ).addOnSuccessListener {
                                Log.i("DataSyncSender", "Notify sent to ${node.id}")
                            }.addOnFailureListener { e ->
                                Log.w("DataSyncSender", "Notify failed to ${node.id}", e)
                            }
                        }
                    }

                val snapshot = DbSnapshot(exercises = exercises, workoutSessions = workoutSessions)
                val json = Json.encodeToString(DbSnapshot.serializer(), snapshot)
                val bytes = json.toByteArray(Charsets.UTF_8)
                val asset = Asset.createFromBytes(bytes)

                val putDataMapReq = PutDataMapRequest.create("/db-sync")
                putDataMapReq.dataMap.putLong("syncTime", System.currentTimeMillis())
                putDataMapReq.dataMap.putAsset("dbAsset", asset)
                val request = putDataMapReq.asPutDataRequest().setUrgent()

                Wearable.getDataClient(appContext).putDataItem(request)
                    .addOnSuccessListener { _ ->
                        Log.i("DataSyncSender", "Successfully sent DB snapshot: ${exercises.size} exercises, ${workoutSessions.size} sessions")
                        CoroutineScope(Dispatchers.Main).launch { onResult(true) }
                    }
                    .addOnFailureListener { e ->
                        Log.w("DataSyncSender", "putDataItem failed, attempting channel fallback", e)
                        sendViaChannelFallback(appContext, bytes, onResult)
                    }
            } catch (e: Exception) {
                Log.e("DataSyncSender", "Failed to serialize/send snapshot", e)
                withContext(Dispatchers.Main) { onResult(false) }
            }
        }
    }

    @Deprecated("Use sendDbSnapshot with workoutSessions parameter")
    fun sendDbSnapshot(context: Context, trainings: List<Exercise>) {
        sendDbSnapshot(context, trainings, emptyList())
    }

    private fun sendViaChannelFallback(
        context: Context,
        bytes: ByteArray,
        onResult: (Boolean) -> Unit
    ) {
        Wearable.getNodeClient(context).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    CoroutineScope(Dispatchers.Main).launch { onResult(false) }
                    return@addOnSuccessListener
                }
                val remaining = AtomicInteger(nodes.size)
                var anySuccess = false

                fun finishOne(success: Boolean) {
                    if (success) anySuccess = true
                    if (remaining.decrementAndGet() == 0) {
                        CoroutineScope(Dispatchers.Main).launch { onResult(anySuccess) }
                    }
                }

                nodes.forEach { node ->
                    Wearable.getChannelClient(context).openChannel(node.id, "db-sync-channel")
                        .addOnSuccessListener { channel ->
                            Wearable.getChannelClient(context).getOutputStream(channel)
                                .addOnSuccessListener { outStream: OutputStream ->
                                    try {
                                        outStream.write(bytes)
                                        outStream.flush()
                                        outStream.close()
                                        Log.i("DataSyncSender", "Sent snapshot via channel to ${node.id}")
                                        finishOne(true)
                                    } catch (e: Exception) {
                                        Log.e("DataSyncSender", "Failed writing to channel for ${node.id}", e)
                                        finishOne(false)
                                    }
                                }
                                .addOnFailureListener { e: Exception ->
                                    Log.e("DataSyncSender", "Failed getting channel output for ${node.id}", e)
                                    finishOne(false)
                                }
                        }
                        .addOnFailureListener { e: Exception ->
                            Log.e("DataSyncSender", "Failed to open channel for ${node.id}", e)
                            finishOne(false)
                        }
                }
            }
            .addOnFailureListener { e ->
                Log.e("DataSyncSender", "Failed to list nodes for channel fallback", e)
                CoroutineScope(Dispatchers.Main).launch { onResult(false) }
            }
    }
}
