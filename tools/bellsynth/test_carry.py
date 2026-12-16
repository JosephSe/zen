"""Run with python -m unittest discover tools/bellsynth."""
import unittest
import wave

import numpy as np

import bellsynth as synth


class CarryTest(unittest.TestCase):
    def test_shipped_pcm(self):
        self.assertEqual(len(synth.CARRIES), 4)
        for spec in synth.CARRIES:
            with self.subTest(sound=spec.sound_id):
                signal = synth.render_carry(spec)
                self.assertEqual(len(signal), 134400)
                self.assertEqual(signal[0], 0)
                self.assertEqual(signal[-1], 0)
                self.assertLess(max(abs(signal[1]), abs(signal[-2])), 1e-7)
                self.assertLessEqual(np.max(abs(signal)), 10 ** (synth.PEAK_CEILING_DBFS / 20))
                rms_db = 10 * np.log10(np.mean(signal[:96000] ** 2))
                self.assertAlmostEqual(rms_db, synth.TARGET_RMS_DBFS)
                with wave.open(str(synth.DEFAULT_OUT / (spec.sound_id + ".wav"))) as wav:
                    self.assertEqual(wav.getframerate(), 48000)
                    self.assertEqual(wav.readframes(wav.getnframes()), synth.to_pcm16(signal))
