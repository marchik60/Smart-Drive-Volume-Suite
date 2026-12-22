    fun launchAppInFrameBounds(
        context: Context,
        packageName: String,
        boundsPx: Rect
    ): Boolean {
        if (packageName.isBlank()) return false
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        )

        val safeBounds = Rect(
            boundsPx.left.coerceAtLeast(0),
            boundsPx.top.coerceAtLeast(0),
            boundsPx.right.coerceAtLeast(boundsPx.left + 160),
            boundsPx.bottom.coerceAtLeast(boundsPx.top + 160)
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // 1. Попытка запуска в Freeform-окне (mode 5) по точным координатам рамки
            val freeformLaunched = runCatching {
                val opts = ActivityOptions.makeBasic()
                opts.setLaunchBounds(safeBounds)
                runCatching {
                    val m = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    m.invoke(opts, 5)
                }
                context.startActivity(launchIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (freeformLaunched) return true

            // 2. Откат на Split-Screen (mode 3), если прошивка ГУ ограничивает Freeform
            val splitIntent = Intent(launchIntent).apply {
                addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            }
            val splitLaunched = runCatching {
                val opts = ActivityOptions.makeBasic()
                runCatching {
                    val m = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    m.invoke(opts, 3)
                }
                context.startActivity(splitIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (splitLaunched) return true
        }

        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }
