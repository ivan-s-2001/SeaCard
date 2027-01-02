package ru.merrcurys.seacard.core.design.wallet
import org.junit.Test
import org.junit.Assert.assertTrue

class WalletPaletteTest {
    @Test fun allBrandColorsHaveReadableForeground(){
        for(r in 0..255 step 17)for(g in 0..255 step 17)for(b in 0..255 step 17){
            val tone=WalletPalette.cardTone((255 shl 24) or (r shl 16) or (g shl 8) or b)
            val a=WalletPalette.luminance(tone)
            val c=WalletPalette.luminance(WalletPalette.cardForeground(tone))
            assertTrue((maxOf(a,c)+0.05)/(minOf(a,c)+0.05)>=4.5)
        }
    }
    @Test fun matteMaterialIsReadableAcrossBrandColors() {
        for(r in 0..255 step 17)for(g in 0..255 step 17)for(b in 0..255 step 17){
            val color=(255 shl 24) or (r shl 16) or (g shl 8) or b
            val matte=MatteCardColors.of(color)
            assertTrue(matte.accent==color)
            assertTrue(MatteCardColors.contrast(matte.background,matte.foreground)>=4.5)
            assertTrue(WalletPalette.luminance(matte.background)>=0.72)
        }
    }
}