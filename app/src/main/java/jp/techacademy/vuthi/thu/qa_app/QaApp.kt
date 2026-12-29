package jp.techacademy.vuthi.thu.qa_app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue

@Composable
fun QaApp() {

    val auth = remember {
        FirebaseAuth.getInstance()
    }

    var userId by remember {
        mutableStateOf(auth.currentUser?.uid)
    }

    DisposableEffect(auth) {

        val listener =
            FirebaseAuth.AuthStateListener {
                userId = it.currentUser?.uid
            }

        auth.addAuthStateListener(listener)

        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    val uid = userId

    if (uid == null) {

        LoginScreen(auth)

    } else {

        key(uid) {
            QuestionHome(
                userId = uid,
                onLogout = { auth.signOut() }
            )
        }
    }
}

// ログイン画面

@Composable
fun LoginScreen(auth: FirebaseAuth) {

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),

        verticalArrangement =
            Arrangement.spacedBy(16.dp)
    ) {

        Text(
            "Q&A App",
            style = MaterialTheme.typography.headlineLarge
        )

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("メールアドレス") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("パスワード") },
            singleLine = true,
            visualTransformation =
                PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            modifier = Modifier.fillMaxWidth(),

            enabled = !loading &&
                    email.isNotBlank() &&
                    password.isNotBlank(),

            onClick = {

                loading = true
                message = ""

                auth.signInWithEmailAndPassword(
                    email.trim(),
                    password
                ).addOnCompleteListener { task ->

                    loading = false

                    if (!task.isSuccessful) {
                        message = "ログインに失敗しました"
                    }
                }
            }
        ) {
            Text("ログイン")
        }

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),

            enabled = !loading &&
                    email.isNotBlank() &&
                    password.length >= 6,

            onClick = {

                loading = true
                message = ""

                auth.createUserWithEmailAndPassword(
                    email.trim(),
                    password
                ).addOnCompleteListener { task ->

                    loading = false

                    if (!task.isSuccessful) {
                        message = "新規登録に失敗しました"
                    }
                }
            }
        ) {
            Text("新規ユーザー登録")
        }

        if (loading) {
            CircularProgressIndicator()
        }

        if (message.isNotBlank()) {
            Text(
                message,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

// 質問一覧・お気に入り一覧画面

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionHome(
    userId: String,
    onLogout: () -> Unit
) {

    val db = remember {
        FirebaseFirestore.getInstance()
    }

    val repository = remember {
        FavoriteRepository()
    }

    var questions by remember {
        mutableStateOf<List<QaQuestion>>(emptyList())
    }

    var favoriteIds by remember {
        mutableStateOf<Set<String>>(emptySet())
    }

    var pendingIds by remember {
        mutableStateOf<Set<String>>(emptySet())
    }

    var questionsReady by remember {
        mutableStateOf(false)
    }

    var favoritesReady by remember {
        mutableStateOf(false)
    }

    var selectedId by remember {
        mutableStateOf<String?>(null)
    }

    var showFavorites by remember {
        mutableStateOf(false)
    }

    var showPost by remember {
        mutableStateOf(false)
    }

    var errorMessage by remember {
        mutableStateOf("")
    }

    DisposableEffect(userId) {

        val questionListener = db
            .collection("questions")
            .addSnapshotListener { snapshot, error ->

                if (error != null) {

                    errorMessage = "質問の取得に失敗しました"
                    questionsReady = false

                } else if (snapshot != null) {

                    questions = snapshot.documents
                        .sortedByDescending {
                            it.getTimestamp("createdAt")?.seconds ?: 0L
                        }
                        .map { document ->

                            QaQuestion(
                                uid = document.id,
                                title = document.getString("title")
                                    .orEmpty(),
                                body = document.getString("body")
                                    .orEmpty(),
                                authorUid = document.getString("authorUid")
                                    .orEmpty()
                            )
                        }

                    questionsReady = true
                }
            }

        val favoriteListener = repository.listen(
            userId = userId,

            onChanged = { ids ->
                favoriteIds = ids
                favoritesReady = true
            },

            onError = {
                favoritesReady = false
                errorMessage =
                    "お気に入りの取得に失敗しました"
            }
        )

        onDispose {
            questionListener.remove()
            favoriteListener.remove()
        }
    }

    fun toggleFavorite(questionId: String) {

        if (!favoritesReady ||
            questionId in pendingIds
        ) {
            return
        }

        pendingIds = pendingIds + questionId
        errorMessage = ""

        repository.setFavorite(
            userId = userId,
            questionId = questionId,
            isFavorite = questionId !in favoriteIds,

            onComplete = { error ->

                pendingIds = pendingIds - questionId

                if (error != null) {
                    errorMessage =
                        "お気に入りの更新に失敗しました"
                }
            }
        )
    }

    BackHandler(
        enabled = selectedId != null ||
                showPost ||
                showFavorites
    ) {

        when {
            selectedId != null -> selectedId = null
            showPost -> showPost = false
            else -> showFavorites = false
        }
    }

    Scaffold(

        topBar = {

            TopAppBar(

                title = {

                    Text(
                        when {
                            selectedId != null -> "質問詳細"
                            showPost -> "質問投稿"
                            showFavorites -> "お気に入り"
                            else -> "質問一覧"
                        }
                    )
                },

                navigationIcon = {

                    if (
                        selectedId != null ||
                        showPost ||
                        showFavorites
                    ) {

                        TextButton(
                            onClick = {

                                when {
                                    selectedId != null ->
                                        selectedId = null

                                    showPost ->
                                        showPost = false

                                    else ->
                                        showFavorites = false
                                }
                            }
                        ) {
                            Text("戻る")
                        }
                    }
                },

                actions = {

                    if (selectedId == null && !showPost) {

                        TextButton(
                            onClick = {
                                showFavorites = !showFavorites
                            }
                        ) {

                            Text(
                                if (showFavorites) {
                                    "質問一覧"
                                } else {
                                    "♥ ${favoriteIds.size}"
                                }
                            )
                        }

                        TextButton(onClick = onLogout) {
                            Text("ログアウト")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),

            verticalArrangement =
                Arrangement.spacedBy(12.dp)
        ) {

            if (errorMessage.isNotBlank()) {

                Text(
                    errorMessage,
                    color = MaterialTheme.colorScheme.error
                )
            }

            val selectedQuestion = questions.find {
                it.uid == selectedId
            }

            when {

                selectedId != null -> {

                    if (selectedQuestion != null) {

                        QuestionDetailScreen(
                            question = selectedQuestion,
                            userId = userId,
                            isFavorite =
                                selectedQuestion.uid in favoriteIds,

                            favoriteEnabled =
                                favoritesReady &&
                                        selectedQuestion.uid !in pendingIds,

                            onFavoriteClick = {
                                toggleFavorite(
                                    selectedQuestion.uid
                                )
                            }
                        )

                    } else {
                        Text("質問が見つかりません")
                    }
                }

                showPost -> {

                    QuestionPostScreen(
                        userId = userId,
                        onPosted = {
                            showPost = false
                        }
                    )
                }

                else -> {

                    if (!showFavorites) {

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showPost = true
                            }
                        ) {
                            Text("＋ 質問を投稿")
                        }
                    }

                    val displayQuestions =
                        if (showFavorites) {

                            questions.filter {
                                it.uid in favoriteIds
                            }

                        } else {
                            questions
                        }

                    if (!questionsReady ||
                        (showFavorites && !favoritesReady)
                    ) {

                        CircularProgressIndicator()

                    } else if (displayQuestions.isEmpty()) {

                        Text(
                            if (showFavorites) {
                                "お気に入りの質問はありません"
                            } else {
                                "質問はまだありません"
                            }
                        )
                    }

                    LazyColumn(

                        modifier = Modifier.weight(1f),

                        verticalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {

                        items(
                            items = displayQuestions,
                            key = { it.uid }
                        ) { question ->

                            QuestionCard(
                                question = question,
                                isFavorite =
                                    question.uid in favoriteIds,

                                favoriteEnabled =
                                    favoritesReady &&
                                            question.uid !in pendingIds,

                                onClick = {
                                    selectedId = question.uid
                                },

                                onFavoriteClick = {
                                    toggleFavorite(question.uid)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

// 質問カード

@Composable
fun QuestionCard(
    question: QaQuestion,
    isFavorite: Boolean,
    favoriteEnabled: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit
) {

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {

        Row(
            modifier = Modifier.padding(16.dp),

            verticalAlignment =
                Alignment.CenterVertically
        ) {

            Column(
                modifier = Modifier.weight(1f)
            ) {

                Text(
                    question.title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    question.body,
                    maxLines = 2
                )
            }

            FavoriteButton(
                isFavorite = isFavorite,
                enabled = favoriteEnabled,
                onClick = onFavoriteClick
            )
        }
    }
}

// お気に入りボタン

@Composable
fun FavoriteButton(
    isFavorite: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {

    TextButton(
        enabled = enabled,
        onClick = onClick,

        colors = ButtonDefaults.textButtonColors(
            contentColor = if (isFavorite) {
                Color(0xFFE53935)
            } else {
                Color.Gray
            }
        )
    ) {

        Text(
            text = if (isFavorite) {
                "♥"
            } else {
                "♡"
            },
            style = MaterialTheme.typography.headlineMedium
        )
    }
}

// 質問投稿画面

@Composable
fun QuestionPostScreen(
    userId: String,
    onPosted: () -> Unit
) {

    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),

        verticalArrangement =
            Arrangement.spacedBy(12.dp)
    ) {

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("質問タイトル") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text("質問内容") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            modifier = Modifier.fillMaxWidth(),

            enabled = !posting &&
                    title.isNotBlank() &&
                    body.isNotBlank(),

            onClick = {

                posting = true
                error = ""

                FirebaseFirestore.getInstance()
                    .collection("questions")
                    .add(
                        mapOf(
                            "title" to title.trim(),
                            "body" to body.trim(),
                            "authorUid" to userId,
                            "createdAt" to
                                    FieldValue.serverTimestamp()
                        )
                    )
                    .addOnSuccessListener {
                        posting = false
                        onPosted()
                    }
                    .addOnFailureListener {
                        posting = false
                        error = "質問の投稿に失敗しました"
                    }
            }
        ) {
            Text("投稿する")
        }

        if (error.isNotBlank()) {
            Text(error)
        }
    }
}

// 質問詳細画面

@Composable
fun QuestionDetailScreen(
    question: QaQuestion,
    userId: String,
    isFavorite: Boolean,
    favoriteEnabled: Boolean,
    onFavoriteClick: () -> Unit
) {

    val answerRef = remember(question.uid) {

        FirebaseFirestore.getInstance()
            .collection("questions")
            .document(question.uid)
            .collection("answers")
    }

    var answers by remember(question.uid) {
        mutableStateOf<List<String>>(emptyList())
    }

    var answerText by remember(question.uid) {
        mutableStateOf("")
    }

    var error by remember { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }

    DisposableEffect(question.uid) {

        val listener = answerRef
            .addSnapshotListener { snapshot, e ->

                if (e != null) {

                    error = "回答の取得に失敗しました"

                } else if (snapshot != null) {

                    answers = snapshot.documents
                        .sortedBy {
                            it.getTimestamp("createdAt")?.seconds ?: 0L
                        }
                        .map {
                            it.getString("body").orEmpty()
                        }
                }
            }

        onDispose {
            listener.remove()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),

        verticalArrangement =
            Arrangement.spacedBy(12.dp)
    ) {

        Text(
            question.title,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineSmall
        )

        Text(question.body)

        // 必須課題：詳細画面のお気に入りボタン

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = favoriteEnabled,
            onClick = onFavoriteClick
        ) {

            Text(
                text = if (isFavorite) {
                    "♥ お気に入りから削除"
                } else {
                    "♡ お気に入りに登録"
                },

                color = if (isFavorite) {
                    Color(0xFFE53935)
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }

        HorizontalDivider()

        Text(
            "回答一覧",
            style = MaterialTheme.typography.titleLarge
        )

        if (answers.isEmpty()) {
            Text("回答はまだありません")
        }

        answers.forEach { answer ->

            Card(
                modifier = Modifier.fillMaxWidth()
            ) {

                Text(
                    answer,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        OutlinedTextField(
            value = answerText,
            onValueChange = { answerText = it },
            label = { Text("回答を入力") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )

        Button(
            modifier = Modifier.fillMaxWidth(),

            enabled = !posting &&
                    answerText.isNotBlank(),

            onClick = {

                posting = true
                error = ""

                answerRef.add(
                    mapOf(
                        "body" to answerText.trim(),
                        "authorUid" to userId,
                        "createdAt" to
                                FieldValue.serverTimestamp()
                    )
                ).addOnSuccessListener {

                    answerText = ""
                    posting = false

                }.addOnFailureListener {

                    posting = false
                    error = "回答の投稿に失敗しました"
                }
            }
        ) {

            Text("回答する")
        }

        if (error.isNotBlank()) {
            Text(error)
        }
    }
}