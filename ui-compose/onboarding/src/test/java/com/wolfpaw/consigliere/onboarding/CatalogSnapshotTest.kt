package com.wolfpaw.consigliere.onboarding

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test

/** Real compiled Android Compose renders. Candidates, not user-approved golden images. */
class CatalogSnapshotTest {
    @get:Rule val paparazzi=Paparazzi(deviceConfig=DeviceConfig.PIXEL_5.copy(screenWidth=390,screenHeight=844,density=Density.MEDIUM,xdpi=160,ydpi=160,softButtons=false,locale="ru"),theme="android:style/Theme.Material.NoActionBar",showSystemUi=false)
    @Test fun screen1_01(){paparazzi.snapshot(name="1.01"){ConsigliereIntroTheme {ConsigliereScreen("1.01")}}}
    @Test fun screen1_02(){paparazzi.snapshot(name="1.02"){ConsigliereIntroTheme {ConsigliereScreen("1.02")}}}
    @Test fun screen1_03(){paparazzi.snapshot(name="1.03"){ConsigliereIntroTheme {ConsigliereScreen("1.03")}}}
    @Test fun screen1_04(){paparazzi.snapshot(name="1.04"){ConsigliereIntroTheme {ConsigliereScreen("1.04")}}}
    @Test fun screen1_05(){paparazzi.snapshot(name="1.05"){ConsigliereIntroTheme {ConsigliereScreen("1.05")}}}
    @Test fun screen1_06(){paparazzi.snapshot(name="1.06"){ConsigliereIntroTheme {ConsigliereScreen("1.06")}}}
    @Test fun screen1_07(){paparazzi.snapshot(name="1.07"){ConsigliereIntroTheme {ConsigliereScreen("1.07")}}}
    @Test fun screen1_08(){paparazzi.snapshot(name="1.08"){ConsigliereIntroTheme {ConsigliereScreen("1.08")}}}
    @Test fun screen1_09(){paparazzi.snapshot(name="1.09"){ConsigliereIntroTheme {ConsigliereScreen("1.09")}}}
    @Test fun screen1_10(){paparazzi.snapshot(name="1.10"){ConsigliereIntroTheme {ConsigliereScreen("1.10")}}}
    @Test fun screen1_11(){paparazzi.snapshot(name="1.11"){ConsigliereIntroTheme {ConsigliereScreen("1.11")}}}
    @Test fun screen1_12(){paparazzi.snapshot(name="1.12"){ConsigliereIntroTheme {ConsigliereScreen("1.12")}}}
    @Test fun screen1_13(){paparazzi.snapshot(name="1.13"){ConsigliereIntroTheme {ConsigliereScreen("1.13")}}}
    @Test fun screen1_14(){paparazzi.snapshot(name="1.14"){ConsigliereIntroTheme {ConsigliereScreen("1.14")}}}
    @Test fun screen1_15(){paparazzi.snapshot(name="1.15"){ConsigliereIntroTheme {ConsigliereScreen("1.15")}}}
    @Test fun screen1_16(){paparazzi.snapshot(name="1.16"){ConsigliereIntroTheme {ConsigliereScreen("1.16")}}}
    @Test fun screen1_17(){paparazzi.snapshot(name="1.17"){ConsigliereIntroTheme {ConsigliereScreen("1.17")}}}
    @Test fun screen1_18(){paparazzi.snapshot(name="1.18"){ConsigliereIntroTheme {ConsigliereScreen("1.18")}}}
    @Test fun screen1_19(){paparazzi.snapshot(name="1.19"){ConsigliereIntroTheme {ConsigliereScreen("1.19")}}}
    @Test fun screen1_20(){paparazzi.snapshot(name="1.20"){ConsigliereIntroTheme {ConsigliereScreen("1.20")}}}
    @Test fun screen1_21(){paparazzi.snapshot(name="1.21"){ConsigliereIntroTheme {ConsigliereScreen("1.21")}}}
    @Test fun screen1_22(){paparazzi.snapshot(name="1.22"){ConsigliereIntroTheme {ConsigliereScreen("1.22")}}}
    @Test fun screen2_01(){paparazzi.snapshot(name="2.01"){ConsigliereIntroTheme {ConsigliereScreen("2.01")}}}
    @Test fun screen2_02(){paparazzi.snapshot(name="2.02"){ConsigliereIntroTheme {ConsigliereScreen("2.02")}}}
    @Test fun screen2_03(){paparazzi.snapshot(name="2.03"){ConsigliereIntroTheme {ConsigliereScreen("2.03")}}}
    @Test fun screen2_04(){paparazzi.snapshot(name="2.04"){ConsigliereIntroTheme {ConsigliereScreen("2.04")}}}
    @Test fun screen2_05(){paparazzi.snapshot(name="2.05"){ConsigliereIntroTheme {ConsigliereScreen("2.05")}}}
    @Test fun screen2_06(){paparazzi.snapshot(name="2.06"){ConsigliereIntroTheme {ConsigliereScreen("2.06")}}}
    @Test fun screen2_07(){paparazzi.snapshot(name="2.07"){ConsigliereIntroTheme {ConsigliereScreen("2.07")}}}
    @Test fun screen2_08(){paparazzi.snapshot(name="2.08"){ConsigliereIntroTheme {ConsigliereScreen("2.08")}}}
    @Test fun screen2_09(){paparazzi.snapshot(name="2.09"){ConsigliereIntroTheme {ConsigliereScreen("2.09")}}}
    @Test fun screen2_10(){paparazzi.snapshot(name="2.10"){ConsigliereIntroTheme {ConsigliereScreen("2.10")}}}
    @Test fun screen2_11(){paparazzi.snapshot(name="2.11"){ConsigliereIntroTheme {ConsigliereScreen("2.11")}}}
    @Test fun screen2_12(){paparazzi.snapshot(name="2.12"){ConsigliereIntroTheme {ConsigliereScreen("2.12")}}}
    @Test fun screen2_13(){paparazzi.snapshot(name="2.13"){ConsigliereIntroTheme {ConsigliereScreen("2.13")}}}
    @Test fun screen2_14(){paparazzi.snapshot(name="2.14"){ConsigliereIntroTheme {ConsigliereScreen("2.14")}}}
    @Test fun screen2_15(){paparazzi.snapshot(name="2.15"){ConsigliereIntroTheme {ConsigliereScreen("2.15")}}}
    @Test fun screen2_16(){paparazzi.snapshot(name="2.16"){ConsigliereIntroTheme {ConsigliereScreen("2.16")}}}
    @Test fun screen2_17(){paparazzi.snapshot(name="2.17"){ConsigliereIntroTheme {ConsigliereScreen("2.17")}}}
    @Test fun screen2_18(){paparazzi.snapshot(name="2.18"){ConsigliereIntroTheme {ConsigliereScreen("2.18")}}}
    @Test fun screen2_19(){paparazzi.snapshot(name="2.19"){ConsigliereIntroTheme {ConsigliereScreen("2.19")}}}
    @Test fun screen2_20(){paparazzi.snapshot(name="2.20"){ConsigliereIntroTheme {ConsigliereScreen("2.20")}}}
    @Test fun screen2_21(){paparazzi.snapshot(name="2.21"){ConsigliereIntroTheme {ConsigliereScreen("2.21")}}}
    @Test fun screen2_22(){paparazzi.snapshot(name="2.22"){ConsigliereIntroTheme {ConsigliereScreen("2.22")}}}
    @Test fun screen2_23(){paparazzi.snapshot(name="2.23"){ConsigliereIntroTheme {ConsigliereScreen("2.23")}}}
    @Test fun screen2_24(){paparazzi.snapshot(name="2.24"){ConsigliereIntroTheme {ConsigliereScreen("2.24")}}}
    @Test fun screen2_25(){paparazzi.snapshot(name="2.25"){ConsigliereIntroTheme {ConsigliereScreen("2.25")}}}
    @Test fun screen2_26(){paparazzi.snapshot(name="2.26"){ConsigliereIntroTheme {ConsigliereScreen("2.26")}}}
    @Test fun screen2_27(){paparazzi.snapshot(name="2.27"){ConsigliereIntroTheme {ConsigliereScreen("2.27")}}}
    @Test fun screen3_01(){paparazzi.snapshot(name="3.01"){ConsigliereIntroTheme {ConsigliereScreen("3.01")}}}
    @Test fun screen3_02(){paparazzi.snapshot(name="3.02"){ConsigliereIntroTheme {ConsigliereScreen("3.02")}}}
    @Test fun screen3_03(){paparazzi.snapshot(name="3.03"){ConsigliereIntroTheme {ConsigliereScreen("3.03")}}}
    @Test fun screen3_04(){paparazzi.snapshot(name="3.04"){ConsigliereIntroTheme {ConsigliereScreen("3.04")}}}
    @Test fun screen3_06(){paparazzi.snapshot(name="3.06"){ConsigliereIntroTheme {ConsigliereScreen("3.06")}}}
    @Test fun screen3_07(){paparazzi.snapshot(name="3.07"){ConsigliereIntroTheme {ConsigliereScreen("3.07")}}}
    @Test fun screen3_08(){paparazzi.snapshot(name="3.08"){ConsigliereIntroTheme {ConsigliereScreen("3.08")}}}
    @Test fun screen3_09(){paparazzi.snapshot(name="3.09"){ConsigliereIntroTheme {ConsigliereScreen("3.09")}}}
    @Test fun screen3_10(){paparazzi.snapshot(name="3.10"){ConsigliereIntroTheme {ConsigliereScreen("3.10")}}}
    @Test fun screen3_11(){paparazzi.snapshot(name="3.11"){ConsigliereIntroTheme {ConsigliereScreen("3.11")}}}
    @Test fun screen3_12(){paparazzi.snapshot(name="3.12"){ConsigliereIntroTheme {ConsigliereScreen("3.12")}}}
    @Test fun screen3_13(){paparazzi.snapshot(name="3.13"){ConsigliereIntroTheme {ConsigliereScreen("3.13")}}}
    @Test fun screen3_14(){paparazzi.snapshot(name="3.14"){ConsigliereIntroTheme {ConsigliereScreen("3.14")}}}
    @Test fun screen3_15(){paparazzi.snapshot(name="3.15"){ConsigliereIntroTheme {ConsigliereScreen("3.15")}}}
    @Test fun screen3_16(){paparazzi.snapshot(name="3.16"){ConsigliereIntroTheme {ConsigliereScreen("3.16")}}}
    @Test fun screen3_17(){paparazzi.snapshot(name="3.17"){ConsigliereIntroTheme {ConsigliereScreen("3.17")}}}
    @Test fun screen3_18(){paparazzi.snapshot(name="3.18"){ConsigliereIntroTheme {ConsigliereScreen("3.18")}}}
    @Test fun screen3_19(){paparazzi.snapshot(name="3.19"){ConsigliereIntroTheme {ConsigliereScreen("3.19")}}}
    @Test fun screen3_20(){paparazzi.snapshot(name="3.20"){ConsigliereIntroTheme {ConsigliereScreen("3.20")}}}
    @Test fun screen3_21(){paparazzi.snapshot(name="3.21"){ConsigliereIntroTheme {ConsigliereScreen("3.21")}}}
    @Test fun screen3_22(){paparazzi.snapshot(name="3.22"){ConsigliereIntroTheme {ConsigliereScreen("3.22")}}}
    @Test fun screen3_23(){paparazzi.snapshot(name="3.23"){ConsigliereIntroTheme {ConsigliereScreen("3.23")}}}
    @Test fun screen3_24(){paparazzi.snapshot(name="3.24"){ConsigliereIntroTheme {ConsigliereScreen("3.24")}}}
    @Test fun screen3_25(){paparazzi.snapshot(name="3.25"){ConsigliereIntroTheme {ConsigliereScreen("3.25")}}}
    @Test fun screen3_26(){paparazzi.snapshot(name="3.26"){ConsigliereIntroTheme {ConsigliereScreen("3.26")}}}
    @Test fun screen3_27(){paparazzi.snapshot(name="3.27"){ConsigliereIntroTheme {ConsigliereScreen("3.27")}}}
    @Test fun screen4_01(){paparazzi.snapshot(name="4.01"){ConsigliereIntroTheme {ConsigliereScreen("4.01")}}}
    @Test fun screen4_02(){paparazzi.snapshot(name="4.02"){ConsigliereIntroTheme {ConsigliereScreen("4.02")}}}
    @Test fun screen4_03(){paparazzi.snapshot(name="4.03"){ConsigliereIntroTheme {ConsigliereScreen("4.03")}}}
    @Test fun screen4_04(){paparazzi.snapshot(name="4.04"){ConsigliereIntroTheme {ConsigliereScreen("4.04")}}}
    @Test fun screen4_05(){paparazzi.snapshot(name="4.05"){ConsigliereIntroTheme {ConsigliereScreen("4.05")}}}
    @Test fun screen4_06(){paparazzi.snapshot(name="4.06"){ConsigliereIntroTheme {ConsigliereScreen("4.06")}}}
    @Test fun screen4_07(){paparazzi.snapshot(name="4.07"){ConsigliereIntroTheme {ConsigliereScreen("4.07")}}}
    @Test fun screen4_08(){paparazzi.snapshot(name="4.08"){ConsigliereIntroTheme {ConsigliereScreen("4.08")}}}
    @Test fun screen4_09(){paparazzi.snapshot(name="4.09"){ConsigliereIntroTheme {ConsigliereScreen("4.09")}}}
    @Test fun screen4_10(){paparazzi.snapshot(name="4.10"){ConsigliereIntroTheme {ConsigliereScreen("4.10")}}}
    @Test fun screen4_11(){paparazzi.snapshot(name="4.11"){ConsigliereIntroTheme {ConsigliereScreen("4.11")}}}
    @Test fun screen4_12(){paparazzi.snapshot(name="4.12"){ConsigliereIntroTheme {ConsigliereScreen("4.12")}}}
    @Test fun screen4_13(){paparazzi.snapshot(name="4.13"){ConsigliereIntroTheme {ConsigliereScreen("4.13")}}}
    @Test fun screen4_14(){paparazzi.snapshot(name="4.14"){ConsigliereIntroTheme {ConsigliereScreen("4.14")}}}
    @Test fun screen4_15(){paparazzi.snapshot(name="4.15"){ConsigliereIntroTheme {ConsigliereScreen("4.15")}}}
    @Test fun screen4_16(){paparazzi.snapshot(name="4.16"){ConsigliereIntroTheme {ConsigliereScreen("4.16")}}}
    @Test fun screen4_17(){paparazzi.snapshot(name="4.17"){ConsigliereIntroTheme {ConsigliereScreen("4.17")}}}
    @Test fun screen4_18(){paparazzi.snapshot(name="4.18"){ConsigliereIntroTheme {ConsigliereScreen("4.18")}}}
    @Test fun screen4_19(){paparazzi.snapshot(name="4.19"){ConsigliereIntroTheme {ConsigliereScreen("4.19")}}}
    @Test fun screen4_20(){paparazzi.snapshot(name="4.20"){ConsigliereIntroTheme {ConsigliereScreen("4.20")}}}
    @Test fun screen4_21(){paparazzi.snapshot(name="4.21"){ConsigliereIntroTheme {ConsigliereScreen("4.21")}}}
    @Test fun screen4_22(){paparazzi.snapshot(name="4.22"){ConsigliereIntroTheme {ConsigliereScreen("4.22")}}}
}

class LandscapeSnapshotTest {
    @get:Rule val paparazzi=Paparazzi(deviceConfig=DeviceConfig.PIXEL_5.copy(screenWidth=844,screenHeight=390,orientation=com.android.resources.ScreenOrientation.LANDSCAPE,density=Density.MEDIUM,xdpi=160,ydpi=160,softButtons=false,locale="ru"),theme="android:style/Theme.Material.NoActionBar",showSystemUi=false)
    @Test fun screen3_05(){paparazzi.snapshot(name="3.05"){ConsigliereIntroTheme {ConsigliereScreen("3.05")}}}
}
