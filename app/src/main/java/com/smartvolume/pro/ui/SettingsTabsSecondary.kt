fun DrawScope.DrawDetailedVehicle(
    bodyType: VehicleBodyType,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    wheelRotation: Float,
    canvasWidth: Float,
    lightSweepPhase: Float = 0.55f
) {
    val holoFill = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF38BDF8).copy(alpha = 0.34f),
            Color(0xFF0EA5E9).copy(alpha = 0.14f),
            Color(0xFF34D399).copy(alpha = 0.24f)
        ),
        startY = top,
        endY = top + height
    )
    val neonCyan = Color(0xFF38BDF8)
    val neonEmerald = Color(0xFF34D399)

    fun drawWheel(cx: Float, cy: Float, radius: Float) {
        drawCircle(color = Color(0xFF030812), radius = radius * 1.12f, center = Offset(cx, cy))
        drawCircle(
            color = neonCyan,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2.0f)
        )
        val rimR = radius * 0.68f
        drawCircle(
            color = neonEmerald,
            radius = rimR,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6f)
        )
        rotate(degrees = wheelRotation, pivot = Offset(cx, cy)) {
            for (i in 0 until 5) {
                val a = Math.toRadians((i * 72.0)).toFloat()
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(a) * rimR, cy + sin(a) * rimR),
                    strokeWidth = 1.5f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    val wheelR = if (bodyType == VehicleBodyType.SUV || bodyType == VehicleBodyType.PICKUP) {
        height * 0.25f
    } else {
        height * 0.22f
    }
    val wheelY = top + height - wheelR
    val rearX = left + width * 0.22f
    val frontX = left + width * 0.80f

    val body = Path().apply {
        when (bodyType) {
            VehicleBodyType.MOTORCYCLE -> {
                moveTo(left + width * 0.20f, top + height * 0.72f)
                lineTo(left + width * 0.14f, top + height * 0.42f)
                lineTo(left + width * 0.42f, top + height * 0.46f)
                lineTo(left + width * 0.58f, top + height * 0.24f)
                lineTo(left + width * 0.76f, top + height * 0.34f)
                lineTo(left + width * 0.86f, top + height * 0.54f)
                lineTo(left + width * 0.66f, top + height * 0.74f)
                close()
            }
            VehicleBodyType.PICKUP -> {
                moveTo(left + width * 0.04f, top + height * 0.74f)
                lineTo(left + width * 0.05f, top + height * 0.44f)
                lineTo(left + width * 0.42f, top + height * 0.44f)
                lineTo(left + width * 0.45f, top + height * 0.18f)
                lineTo(left + width * 0.66f, top + height * 0.18f)
                lineTo(left + width * 0.76f, top + height * 0.44f)
                lineTo(left + width * 0.96f, top + height * 0.48f)
                lineTo(left + width * 0.96f, top + height * 0.74f)
                close()
            }
            VehicleBodyType.CAMPER -> {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                lineTo(left + width * 0.05f, top + height * 0.12f)
                lineTo(left + width * 0.74f, top + height * 0.12f)
                lineTo(left + width * 0.82f, top + height * 0.42f)
                lineTo(left + width * 0.96f, top + height * 0.52f)
                lineTo(left + width * 0.95f, top + height * 0.75f)
                close()
            }
            VehicleBodyType.TRACTOR_TRUCK -> {
                moveTo(left + width * 0.06f, top + height * 0.75f)
                lineTo(left + width * 0.06f, top + height * 0.60f)
                lineTo(left + width * 0.54f, top + height * 0.60f)
                lineTo(left + width * 0.54f, top + height * 0.10f)
                lineTo(left + width * 0.82f, top + height * 0.10f)
                lineTo(left + width * 0.95f, top + height * 0.44f)
                lineTo(left + width * 0.95f, top + height * 0.75f)
                close()
            }
            VehicleBodyType.CARGO_TRUCK -> {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                lineTo(left + width * 0.05f, top + height * 0.12f)
                lineTo(left + width * 0.64f, top + height * 0.12f)
                lineTo(left + width * 0.64f, top + height * 0.22f)
                lineTo(left + width * 0.82f, top + height * 0.22f)
                lineTo(left + width * 0.95f, top + height * 0.48f)
                lineTo(left + width * 0.95f, top + height * 0.75f)
                close()
            }
            VehicleBodyType.COUPE -> {
                moveTo(left + width * 0.05f, top + height * 0.76f)
                lineTo(left + width * 0.08f, top + height * 0.48f)
                lineTo(left + width * 0.26f, top + height * 0.24f)
                lineTo(left + width * 0.54f, top + height * 0.24f)
                lineTo(left + width * 0.74f, top + height * 0.48f)
                lineTo(left + width * 0.97f, top + height * 0.58f)
                lineTo(left + width * 0.96f, top + height * 0.77f)
                close()
            }
            VehicleBodyType.HATCHBACK_5D, VehicleBodyType.HATCHBACK_3D -> {
                moveTo(left + width * 0.08f, top + height * 0.75f)
                lineTo(left + width * 0.14f, top + height * 0.22f)
                lineTo(left + width * 0.56f, top + height * 0.22f)
                lineTo(left + width * 0.74f, top + height * 0.46f)
                lineTo(left + width * 0.95f, top + height * 0.56f)
                lineTo(left + width * 0.94f, top + height * 0.76f)
                close()
            }
            else -> {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                lineTo(left + width * 0.07f, top + height * 0.46f)
                if (bodyType == VehicleBodyType.WAGON || bodyType == VehicleBodyType.CROSSOVER ||
                    bodyType == VehicleBodyType.SUV || bodyType == VehicleBodyType.MINIVAN
                ) {
                    lineTo(left + width * 0.10f, top + height * 0.20f)
                    lineTo(left + width * 0.56f, top + height * 0.20f)
                } else {
                    lineTo(left + width * 0.18f, top + height * 0.45f)
                    lineTo(left + width * 0.34f, top + height * 0.22f)
                    lineTo(left + width * 0.55f, top + height * 0.22f)
                }
                lineTo(left + width * 0.73f, top + height * 0.46f)
                lineTo(left + width * 0.96f, top + height * 0.56f)
                lineTo(left + width * 0.95f, top + height * 0.76f)
                close()
            }
        }
    }

    drawPath(body, brush = holoFill)
    drawPath(body, color = neonCyan, style = Stroke(width = 2.0f, join = StrokeJoin.Round))

    drawCircle(color = Color(0xFFEF4444), radius = 4.5f, center = Offset(left + width * 0.07f, top + height * 0.52f))
    drawCircle(color = Color(0xFFE0F2FE), radius = 4.5f, center = Offset(left + width * 0.93f, top + height * 0.58f))

    if (bodyType == VehicleBodyType.TRACTOR_TRUCK || bodyType == VehicleBodyType.CARGO_TRUCK) {
        drawWheel(left + width * 0.16f, wheelY, wheelR)
        drawWheel(left + width * 0.36f, wheelY, wheelR)
        drawWheel(left + width * 0.82f, wheelY, wheelR)
    } else {
        drawWheel(rearX, wheelY, wheelR)
        drawWheel(frontX, wheelY, wheelR)
    }
}
