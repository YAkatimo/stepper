# 梯步 Stepper

专为安卓手机（无气压计机型如一加 Ace 3V 也可使用）设计的**爬楼梯锻炼监控与自动分组 App**。

## 核心特性

- **无气压计爬楼 + 坐电梯自动切组**
  - 利用重力传感器（`TYPE_GRAVITY`）与线性加速度（`TYPE_LINEAR_ACCELERATION`）点积投影到真实世界垂直轴，无论手机在裤兜里如何倾斜或倒放，都能准确提取垂直加速度。
  - 结合 `TYPE_STEP_DETECTOR` 与硬件 `TYPE_STEP_COUNTER`（`flush()` 每秒同步）识别爬楼步态，通过电梯下行失重脉冲 + **静止自动切组兜底（默认 15 秒）**，自动完成「爬上去 $\rightarrow$ 坐电梯下来 $\rightarrow$ 下一组」分组。
- **息屏放兜里持续采集**
  - 使用 `health` 类型前台服务（`WorkoutForegroundService`）+ `WakeLock` + 电池优化白名单引导。
  - 整层、识别到电梯、开启新组时通过轻微震动提示（无语音打扰）。
- **负重训练支持**
  - 锻炼页快捷切换负重（`无负重 / +5 / +10 / +15 / +20 kg`），校准页支持 `0 ~ 50 kg` 微调。
  - 热量估算按 `体重 + 额外负重` 计算，并随每次记录保存。
- **实时波形校准与本地历史**
  - 校准页内置垂直加速度实时波形图与红/蓝阈值线，方便带着手机坐电梯实测微调。
  - 锻炼记录本地持久化存储，支持展开查看每组层数与耗时对比。

## 技术栈

- **语言与 UI**：Kotlin + Jetpack Compose（Material 3）
- **最低 / 目标 SDK**：`minSdk 29`（Android 10+） / `targetSdk 35`
- **构建**：Gradle 8.11.1 + AGP 8.7.3 + Kotlin 2.0.21

## 本地构建与测试

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 编译 Debug APK
./gradlew assembleDebug
```

生成的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
