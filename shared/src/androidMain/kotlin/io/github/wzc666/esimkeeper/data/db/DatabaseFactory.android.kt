package io.github.wzc666.esimkeeper.data.db

import android.content.Context
import androidx.room3.Room

const val ESIM_DB_NAME = "esim.db"

/** Android 侧数据库构造：保持文件名与表结构不变。 */
fun createEsimDatabase(context: Context): EsimDatabase =
    Room.databaseBuilder(context, EsimDatabase::class.java, ESIM_DB_NAME)
        .addMigrations(EsimDatabase.MIGRATION_4_5)
        .build()

/** 测试用内存库（allowMainThreadQueries，便于 Robolectric 断言）。 */
fun inMemoryEsimDatabase(context: Context): EsimDatabase =
    Room.inMemoryDatabaseBuilder(context, EsimDatabase::class.java)
        .allowMainThreadQueries()
        .build()
