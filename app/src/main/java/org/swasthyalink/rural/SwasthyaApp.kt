package org.swasthyalink.rural

import android.app.Application
import org.swasthyalink.rural.data.Repository
import org.swasthyalink.rural.mesh.MeshManager
import org.swasthyalink.rural.util.Notifier

class SwasthyaApp : Application() {
    lateinit var notifier: Notifier
        private set
    lateinit var repo: Repository
        private set
    lateinit var mesh: MeshManager
        private set

    override fun onCreate() {
        super.onCreate()
        notifier = Notifier(this)
        repo = Repository(this, notifier)
        mesh = MeshManager(this, repo)
    }
}
