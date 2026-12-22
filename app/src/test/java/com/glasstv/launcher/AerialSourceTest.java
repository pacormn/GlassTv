package com.glasstv.launcher;

import static org.junit.Assert.*;
import org.junit.Test;

public class AerialSourceTest {
 @Test public void appleClipTriesHevcThenH264ExactlyOnce() {
  AerialPlayer.Clip clip = new AerialPlayer.Clip("City",
      "https://example.test/city_HEVC.mov", "https://example.test/city_AVC.mov");
  assertEquals("https://example.test/city_HEVC.mov", clip.source(0));
  assertTrue(clip.canRetry(0));
  assertEquals("https://example.test/city_AVC.mov", clip.source(1));
  assertFalse(clip.canRetry(1));
 }
 @Test public void existingClipKeepsItsSingleSource() {
  AerialPlayer.Clip clip = new AerialPlayer.Clip("Ocean", "https://example.test/sea.mp4");
  assertEquals("https://example.test/sea.mp4", clip.source(0));
  assertFalse(clip.canRetry(0));
 }
}
