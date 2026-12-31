package de.kalle.silentcore

// One session, no public endpoint. Only undo a mute initiated from an unmuted state.
object RestoreOnce {
    @JvmStatic fun main(args: Array<String>) {
        val service = VolumeService()
        if (service.master(-1)) return
        System.out.write(65)
        System.out.flush()
        val command = System.`in`.read()
        if (command == 82 || command == -1) {
            if (!service.master(-1) || !service.master(0)) {
                System.out.write(89)
                System.out.flush()
            }
        }
    }
}
