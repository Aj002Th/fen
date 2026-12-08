package app.fen

import android.app.Application
import app.fen.autobook.capture.ImageImportController
import app.fen.autobook.classify.AutoMapStore
import app.fen.autobook.classify.Classifier
import app.fen.autobook.classify.RuleClassifier
import app.fen.autobook.classify.SqliteAutoMapStore
import app.fen.autobook.ocr.MlKitOcrEngine
import app.fen.autobook.parse.GenericBillParser
import app.fen.autobook.pipeline.RecognitionEngine
import app.fen.autobook.source.SourceDetection
import app.fen.autobook.source.recognizers.AlipayRecognizer
import app.fen.autobook.source.recognizers.DouyinRecognizer
import app.fen.autobook.source.recognizers.GenericRecognizer
import app.fen.autobook.source.recognizers.JdFinanceRecognizer
import app.fen.autobook.source.recognizers.JdRecognizer
import app.fen.autobook.source.recognizers.MeituanRecognizer
import app.fen.autobook.source.recognizers.MeituanTakeoutRecognizer
import app.fen.autobook.source.recognizers.PddRecognizer
import app.fen.autobook.source.recognizers.TaobaoRecognizer
import app.fen.autobook.source.recognizers.UnionpayRecognizer
import app.fen.autobook.source.recognizers.WechatRecognizer
import app.fen.data.AppPrefs
import app.fen.data.FenDb
import app.fen.data.FenRepository
import app.fen.data.sync.AndroidSyncRepository
import app.fen.data.sync.SyncEngine
import app.fen.data.sync.SyncFileNames
import app.fen.data.sync.SyncLocalState
import app.fen.data.sync.SyncSecrets
import app.fen.data.sync.SyncedPrefs
import app.fen.data.sync.WebDavSyncStore
import app.fen.mcp.McpController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FenApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var repository: FenRepository
        private set

    lateinit var prefs: AppPrefs
        private set

    lateinit var syncLocal: SyncLocalState
        private set

    lateinit var syncedPrefs: SyncedPrefs
        private set

    lateinit var syncEngine: SyncEngine
        private set

    lateinit var autoMap: AutoMapStore
        private set

    lateinit var imageImport: ImageImportController
        private set

    lateinit var mcp: McpController
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = AppPrefs(this)
        syncLocal = SyncLocalState(this)
        syncedPrefs = SyncedPrefs(this, prefs).also { it.deviceId = syncLocal.deviceId }

        val db = FenDb(this, deviceId = syncLocal.deviceId)
        val autoMapStore = SqliteAutoMapStore(db)
        repository = FenRepository(
            db = db,
            autoMap = autoMapStore,
            onLocalChange = { if (::syncEngine.isInitialized) syncEngine.onLocalChange() },
            loadOnCreate = false,
        )
        appScope.launch { repository.refresh() }
        autoMap = autoMapStore

        syncEngine = SyncEngine(
            repo = AndroidSyncRepository(repository, syncedPrefs, syncLocal.deviceId),
            local = syncLocal,
            keys = SyncSecrets(this),
            storeFactory = {
                WebDavSyncStore(it, SyncFileNames.forApplicationId(BuildConfig.APPLICATION_ID))
            },
            appVersion = BuildConfig.VERSION_NAME,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )

        imageImport = ImageImportController(
            context = this,
            ocr = MlKitOcrEngine(),
            engine = RecognitionEngine(
                SourceDetection(
                    listOf(
                        WechatRecognizer,
                        AlipayRecognizer,
                        UnionpayRecognizer,
                        JdRecognizer,
                        JdFinanceRecognizer,
                        MeituanRecognizer,
                        MeituanTakeoutRecognizer,
                        PddRecognizer,
                        TaobaoRecognizer,
                        DouyinRecognizer,
                        GenericRecognizer,
                    )
                ),
                GenericBillParser(),
            ),
            classifier = Classifier(
                autoMap,
                RuleClassifier(
                    mapOf(
                        "餐厅" to "餐饮",
                        "外卖" to "餐饮",
                        "咖啡" to "餐饮",
                        "美食" to "餐饮",
                        "地铁" to "交通",
                        "打车" to "交通",
                        "加油" to "交通",
                        "公交" to "交通",
                        "电影" to "娱乐",
                        "游戏" to "娱乐",
                        "药" to "医疗",
                        "门诊" to "医疗",
                        "书" to "学习",
                        "课程" to "学习",
                    )
                ),
            ),
            categories = { repository.readSnapshot().categories },
        )
        mcp = McpController(this, repository, repository)
    }
}
