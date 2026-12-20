package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CapEditDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)

    @Query("SELECT * FROM custom_swatches ORDER BY createdAt ASC")
    fun observeSwatches(): Flow<List<CustomSwatchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSwatch(swatch: CustomSwatchEntity)

    @Query("DELETE FROM custom_swatches WHERE id = :id")
    suspend fun deleteSwatchById(id: String)

    @Query("SELECT * FROM custom_fonts ORDER BY createdAt ASC")
    fun observeCustomFonts(): Flow<List<CustomFontEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomFont(font: CustomFontEntity)

    @Query("DELETE FROM custom_fonts WHERE id = :id")
    suspend fun deleteCustomFontById(id: String)
}
