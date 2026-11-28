package com.comerciopos.app.database

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import javax.inject.Inject
import javax.inject.Singleton

interface TransactionRunner {
    suspend fun <R> runInTransaction(block: suspend () -> R): R
    fun checkpointWal()
}

@Singleton
class RoomTransactionRunner @Inject constructor(
    private val db: PosDatabase
) : TransactionRunner {
    override suspend fun <R> runInTransaction(block: suspend () -> R): R =
        db.withTransaction(block)

    override fun checkpointWal() {
        runCatching {
            db.openHelper.writableDatabase.query(SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)")).close()
        }
    }
}
