package jp.techacademy.vuthi.thu.qa_app

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration

class FavoriteRepository {

    private val db = FirebaseFirestore.getInstance()

    private fun favorites(userId: String) =
        db.collection("users")
            .document(userId)
            .collection("favorites")

    fun listen(
        userId: String,
        onChanged: (Set<String>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {

        return favorites(userId)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    onError(error)
                } else if (snapshot != null) {

                    val questionIds = snapshot.documents
                        .map { it.id }
                        .toSet()

                    onChanged(questionIds)
                }
            }
    }

    fun setFavorite(
        userId: String,
        questionId: String,
        isFavorite: Boolean,
        onComplete: (Exception?) -> Unit
    ) {

        val document = favorites(userId)
            .document(questionId)

        val task = if (isFavorite) {

            document.set(
                mapOf(
                    "questionUid" to questionId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

        } else {

            document.delete()
        }

        task.addOnCompleteListener { result ->

            if (result.isSuccessful) {
                onComplete(null)
            } else {
                onComplete(
                    result.exception
                        ?: Exception("更新に失敗しました")
                )
            }
        }
    }
}