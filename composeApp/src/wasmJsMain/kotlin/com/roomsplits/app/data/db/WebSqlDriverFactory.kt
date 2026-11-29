package com.roomsplits.app.data.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.worker.WebWorkerDriver
import org.w3c.dom.Worker

/** sql.js keeps the database in the worker's memory: the Web cache lasts for the browser session. */
class WebSqlDriverFactory : SqlDriverFactory {
    override suspend fun create(): SqlDriver =
        WebWorkerDriver(sqlJsWorker()).also { RoomSplitsDatabase.Schema.create(it).await() }
}

private fun sqlJsWorker(): Worker =
    js("""new Worker(new URL("@cashapp/sqldelight-sqljs-worker/sqljs.worker.js", import.meta.url))""")
