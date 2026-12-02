package app.lawnchair.data.drawer

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Position of an item (app:<ComponentKey> or folder:<id>) in the paged app drawer. */
@Entity(tableName = "DrawerOrder")
data class DrawerOrderEntity(
    @PrimaryKey val key: String,
    val rank: Int,
)
