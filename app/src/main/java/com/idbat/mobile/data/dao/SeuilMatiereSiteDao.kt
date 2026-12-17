package com.idbat.mobile.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.idbat.mobile.data.entities.SeuilMatiereSiteEntity

@Dao
interface SeuilMatiereSiteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(liens: List<SeuilMatiereSiteEntity>)

    @Query("SELECT * FROM seuil_matiere_site WHERE seuilId IN (:seuilIds)")
    suspend fun getBySeuils(seuilIds: List<Long>): List<SeuilMatiereSiteEntity>

    @Query("DELETE FROM seuil_matiere_site")
    suspend fun clear()
}
