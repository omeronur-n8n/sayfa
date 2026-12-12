package com.omeronur.sayfa.data

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Google ile giriş. google-services.json yoksa kullanılamaz; uygulama yerel modda çalışır. */
object Auth {
    fun available(ctx: Context) = FirebaseApp.getApps(ctx).isNotEmpty() && webClientId(ctx) != null

    fun user(ctx: Context): FirebaseUser? = if (FirebaseApp.getApps(ctx).isNotEmpty()) FirebaseAuth.getInstance().currentUser else null

    fun webClientId(ctx: Context): String? {
        val id = ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName)
        return if (id != 0) ctx.getString(id) else null
    }

    suspend fun signIn(activity: Activity): FirebaseUser {
        val clientId = webClientId(activity) ?: error("Firebase bağlı değil")
        val req = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build()).build()
        val cred = CredentialManager.create(activity).getCredential(activity, req).credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) error("Google hesabı alınamadı")
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        return FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await().user
            ?: error("Giriş tamamlanamadı")
    }

    suspend fun signOut(ctx: Context) {
        if (FirebaseApp.getApps(ctx).isNotEmpty()) FirebaseAuth.getInstance().signOut()
        runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
    }
}

/**
 * Senkronizasyon (Google girişliyse): ilerleme, raf, puan, vurgu ve notlar.
 * Kitap dosyaları eşitlenmez; cihazlar kitapları dosya özetiyle (key) eşleştirir.
 * users/{uid}/sayfa_books/{key} · users/{uid}/sayfa_highlights/{id}
 */
object Cloud {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: Context
    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun uid() = if (::app.isInitialized && Prefs.mode(app) == "google") Auth.user(app)?.uid else null
    private fun col(uid: String, n: String) = FirebaseFirestore.getInstance().collection("users").document(uid).collection(n)

    fun pushBook(b: Book) {
        val u = uid() ?: return
        scope.launch {
            runCatching {
                col(u, "sayfa_books").document(b.key).set(
                    mapOf(
                        "title" to b.title, "author" to b.author, "format" to b.format, "chapter" to b.chapter,
                        "offset" to b.offset.toDouble(), "progress" to b.progress.toDouble(), "shelf" to b.shelf,
                        "rating" to b.rating, "review" to b.review, "favorite" to b.favorite, "tags" to b.tags,
                        "finishedAt" to b.finishedAt, "updatedAt" to System.currentTimeMillis(),
                    ),
                    SetOptions.merge(),
                ).await()
            }
        }
    }

    fun pushHighlight(h: Highlight, bookKey: String) {
        val u = uid() ?: return
        scope.launch {
            runCatching {
                col(u, "sayfa_highlights").document(h.id).set(
                    mapOf("book" to bookKey, "chapter" to h.chapter, "text" to h.text, "note" to h.note,
                        "color" to h.color, "tags" to h.tags, "createdAt" to h.createdAt),
                ).await()
            }
        }
    }

    fun deleteHighlight(id: String) {
        val u = uid() ?: return
        scope.launch { runCatching { col(u, "sayfa_highlights").document(id).delete().await() } }
    }

    /** Buluttaki ilerleme daha yeniyse uygular; vurguları birleştirir; yereldekileri yazar. */
    suspend fun sync() {
        val u = uid() ?: return
        val db = SayfaDb.get(app)
        val books = db.books().list().associateBy { it.key }
        col(u, "sayfa_books").get().await().documents.forEach { d ->
            val b = books[d.id] ?: return@forEach
            val remoteAt = d.getLong("updatedAt") ?: 0
            if (remoteAt > b.openedAt) {
                db.books().update(
                    b.copy(
                        chapter = (d.getLong("chapter") ?: 0).toInt(), offset = (d.getDouble("offset") ?: 0.0).toFloat(),
                        progress = (d.getDouble("progress") ?: 0.0).toFloat(), shelf = d.getString("shelf") ?: b.shelf,
                        rating = (d.getLong("rating") ?: 0).toInt(), review = d.getString("review") ?: "",
                        favorite = d.getBoolean("favorite") ?: false, tags = d.getString("tags") ?: "",
                        finishedAt = d.getLong("finishedAt") ?: 0, openedAt = remoteAt,
                    ),
                )
            }
        }
        val local = db.highlights().list().associateBy { it.id }
        val byKey = books.values.associateBy { it.key }
        col(u, "sayfa_highlights").get().await().documents.forEach { d ->
            if (d.id in local) return@forEach
            val b = byKey[d.getString("book")] ?: return@forEach
            db.highlights().upsert(
                Highlight(d.id, b.id, (d.getLong("chapter") ?: 0).toInt(), d.getString("text") ?: "", d.getString("note") ?: "",
                    d.getString("color") ?: "yellow", d.getString("tags") ?: "", d.getLong("createdAt") ?: 0),
            )
        }
        db.books().list().forEach { pushBook(it) }
        val keys = db.books().list().associate { it.id to it.key }
        db.highlights().list().forEach { h -> keys[h.bookId]?.let { pushHighlight(h, it) } }
    }
}
