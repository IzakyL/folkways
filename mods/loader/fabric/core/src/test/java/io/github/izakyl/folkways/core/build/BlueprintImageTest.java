package io.github.izakyl.folkways.core.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class BlueprintImageTest {
    @Test
    public void nearerBlockWinsInEitherOrderAndTurningRevealsTheOtherBlock() {
        BlueprintImage image = new BlueprintImage(21, 21);
        var near = new BlueprintImage.Voxel(0, 0, 1, 0xFF0000);
        var far = new BlueprintImage.Voxel(0, 0, -1, 0x0000FF);
        for (var blocks : List.of(List.of(near, far), List.of(far, near))) {
            image.render(blocks, 0, 0, 10);
            assertEquals(0xFFD40000, image.pixel(10, 10));
            image.render(blocks, Math.PI, 0, 10);
            assertEquals(0xFF0000D4, image.pixel(10, 10));
        }
    }

    @Test
    public void diagonalViewShadesThreeFacesAndRerenderClearsTheOldImage() {
        BlueprintImage image = new BlueprintImage(32, 32);
        var block = new BlueprintImage.Voxel(0, 0, 0, 0xFFFFFF);
        image.render(List.of(block), Math.PI / 4, Math.PI / 6, 16);
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                colors.add(image.pixel(x, y));
            }
        }
        assertEquals(4, colors.size());
        assertTrue(colors.contains(0));
        image.render(List.of(), 0, 0, 16);
        assertEquals(0, image.pixel(16, 16));
    }

    @Test
    public void zoomIsClippedToThePreview() {
        BlueprintImage image = new BlueprintImage(30, 20);
        image.render(List.of(new BlueprintImage.Voxel(0, 0, 0, 0xFFFFFF)), 0, Math.PI / 2, 100);
        assertEquals(0xFFFFFFFF, image.pixel(0, 0));
        assertEquals(0xFFFFFFFF, image.pixel(29, 19));
    }
}
