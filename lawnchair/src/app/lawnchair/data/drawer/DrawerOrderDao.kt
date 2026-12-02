package app.lawnchair.data.drawer

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery

@Dao
interface DrawerOrderDao {
    @Query("SELECT * FROM DrawerOrder")
    suspend fun getAll(): List<DrawerOrderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<DrawerOrderEntity>)

    @Query("DELETE FROM DrawerOrder")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(items: List<DrawerOrderEntity>) {
        deleteAll()
        insertAll(items)
    }

    @RawQuery
    suspend fun checkpoint(supportSQLiteQuery: SupportSQLiteQuery): Int
}
