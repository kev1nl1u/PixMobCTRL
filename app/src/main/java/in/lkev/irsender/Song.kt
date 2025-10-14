package `in`.lkev.irsender

data class Song(
    val title: String,
    val artist: String,
    val album: String,
    val year: Int,
    val genre: String,
    val duration: String,
    val track_number: Int,
    val disc_number: Int,
    val bpm: Int,
    val key: String,
    val pixmob_ir: List<List<Int>>
)
