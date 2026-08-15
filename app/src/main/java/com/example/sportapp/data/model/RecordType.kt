package com.example.sportapp.data.model

/** How a race segment record was created. */
enum class RecordType {
    /** Finished automatically when the pose crossed the finish line. */
    AUTO,

    /** Finished manually by the user (Next record / Stop all). */
    MANUAL
}
