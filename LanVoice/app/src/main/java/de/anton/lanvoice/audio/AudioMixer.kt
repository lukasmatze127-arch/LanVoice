package de.anton.lanvoice.audio

class AudioMixer {
    fun mix(inputs: List<ShortArray>, volumes: List<Float>): ShortArray {
        if (inputs.isEmpty()) return ShortArray(0)

        // Find max length
        var maxLength = 0
        for (input in inputs) {
            if (input.size > maxLength) maxLength = input.size
        }

        val output = ShortArray(maxLength)

        for (i in 0 until maxLength) {
            var sum = 0f
            for (j in inputs.indices) {
                if (i < inputs[j].size) {
                    val vol = if (j < volumes.size) volumes[j] else 1.0f
                    sum += inputs[j][i] * vol
                }
            }

            if (sum > Short.MAX_VALUE) sum = Short.MAX_VALUE.toFloat()
            if (sum < Short.MIN_VALUE) sum = Short.MIN_VALUE.toFloat()
            output[i] = sum.toInt().toShort()
        }
        return output
    }
}
