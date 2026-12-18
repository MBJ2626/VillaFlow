package tn.villaflow.app.data.sync

import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import tn.villaflow.app.domain.ChangeSignal
import tn.villaflow.app.domain.ChangeSignals

/** The tables published by supabase/migrations, all with the column `property_id` except `properties`. */
private val tables =
    mapOf(
        "activity_logs" to ChangeSignal.DATA,
        "attachments" to ChangeSignal.DATA,
        "categories" to ChangeSignal.DATA,
        "comments" to ChangeSignal.DATA,
        "notifications" to ChangeSignal.DATA,
        // A task ticked on the other phone shows at once (decision of Benja, 18/12/2026).
        "prep_checklist_items" to ChangeSignal.DATA,
        "prep_sessions" to ChangeSignal.DATA,
        "prep_tasks" to ChangeSignal.DATA,
        "property_members" to ChangeSignal.MEMBERSHIP,
        "properties" to ChangeSignal.MEMBERSHIP
    )

class RealtimeSignals(private val realtime: Realtime) : ChangeSignals {
    override fun changes(villaId: String): Flow<ChangeSignal> = channelFlow {
        // Never the same name twice: the server may still be closing the previous one.
        val channel = realtime.channel("villa-$villaId-${UUID.randomUUID()}")
        try {
            tables.forEach { (table, signal) ->
                channel
                    .postgresChangeFlow<PostgresAction>("public") {
                        this.table = table
                        val column = if (table == "properties") "id" else "property_id"
                        filter(column, FilterOperator.EQ, villaId)
                    }.onEach { send(signal) }
                    .launchIn(this)
            }
            // What changed before the server started listening was not announced.
            channel
                .systemFlow()
                .filter { it.status == "ok" }
                .onEach { send(ChangeSignal.DATA) }
                .launchIn(this)
            channel.status
                .filter { it == RealtimeChannel.Status.SUBSCRIBED }
                .onEach { send(ChangeSignal.DATA) }
                .launchIn(this)
            channel.subscribe()
            awaitCancellation()
        } finally {
            withContext(NonCancellable) {
                // A connection opened before the network was lost would only fail later.
                realtime.disconnect()
                realtime.removeChannel(channel)
            }
        }
    }
}
