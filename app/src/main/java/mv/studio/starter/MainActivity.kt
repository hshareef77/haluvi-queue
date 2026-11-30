package mv.haluvi.queue
import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.widget.*
class MainActivity : Activity() {
    private val updater by lazy { mv.haluvi.updates.HaluviUpdater(this) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply { text = "Welcome to your accessible Android project"; textSize = 24f })
            addView(Button(this@MainActivity).apply { text = "Check for updates"; setOnClickListener { updater.check(true) } })
        })
    }
    override fun onResume() { super.onResume(); updater.resume() }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        updater.onActivityResult(requestCode)
    }
}
