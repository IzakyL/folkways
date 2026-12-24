## `aim/<uuid>`
<!-- guide:parts/aim/<uuid> requires=superbwarfare -->

设置 Superb Warfare 固定炮位的原生偏航和俯仰。
实数向量 `[yaw,pitch]`，单位为度。偏航 -360 至 360，俯仰 -90 至 90，负俯仰表示向上。
原生炮塔或迫击炮实际行程可能更窄。适配器支持固定火炮、防御炮塔和 FH-77。
炮塔使用炮手座位，迫击炮使用旁边可触及的站位。在静止、完好且未锁定时写入，等待反馈中的实际角度到位。
迫击炮先设置目标角度再转动，火炮更新瞄准向量。被阻挡或被占用时可能拒绝。移动载具上的武器不是设施部件，由乘员按载具 profile（座位、库存和武器规则）自行选择目标、瞄准和开火。

## `fire/<uuid>`
<!-- guide:parts/fire/<uuid> requires=superbwarfare -->

按下 Superb Warfare 固定炮塔或火炮的原生扳机。
无参数脉冲。炮位须静止、未锁定且由炮手值守。通过 `ammo/<uuid>` 补充兼容的原生备用弹药，
用 `aim/<uuid>` 调整并等瞄准稳定。按下可能开始原生装填并返回忙碌。等待装填完成、原生射击入队并实际发射。
发射前若炮手离开，会被拒绝。再次按下前检查原生武器状态。装填时间随武器而变。
此控制不支持背包供弹装填；移动车载武器由乘员按载具 profile 操作。迫击炮使用 `breech/<uuid>`。

## `ammo/<uuid>`
<!-- guide:parts/ammo/<uuid> requires=superbwarfare -->

在 Superb Warfare 载具的原生弹药容器中存取物品栈。
物品端口。从车体旁补充兼容的备用弹药。存取受原生槽位检查、堆叠上限和实际库存限制，应检查传输回执。
存入成功只补充备用库存，入膛由原生装填处理。只要有容器槽，非迫击炮载具即使没有 Folkways 瞄准或开火信号，
也可能暴露此部件。迫击炮使用单发炮膛部件。

## `breech/<uuid>`
<!-- guide:parts/breech/<uuid> requires=superbwarfare -->

为 Superb Warfare 迫击炮装填并启动原生倒计时。
物品端口，每次成功传输一枚兼容的 `MortarShellItem`。在完好、静止、未锁定的迫击炮旁先设置瞄准，
待反馈到位后存入。存入要求炮管为空且发射计时为零，并以装填者为发射者启动原生发射。计时从 25 刻开始，原生逻辑在剩余 5 刻时检查发射。
没有独立扳机脉冲。下次存入前等待原生计时归零且炮管清空。只有计时已归零时才能取出匹配的炮弹。
发现结果没有此部件的专用计时读数，应使用传输结果和原生状态。

## `attack/<uuid>`
<!-- guide:parts/attack/<uuid> requires=superbwarfare -->

命令有乘员的 Superb Warfare 载具攻击。
数据值为实体 UUID 文本，或方块坐标 `[x,y,z]`：驶向该处并攻击途中遇到的敌人。
由分派到 0 号座位的驾驶员写入，乘员按载具配置的武器规则选择武器。

## `stop/<uuid>`
<!-- guide:parts/stop/<uuid> requires=superbwarfare -->

取消 Superb Warfare 载具的路线和目标。脉冲，由驾驶员写入。

## `loiter/<uuid>`
<!-- guide:parts/loiter/<uuid> requires=superbwarfare -->

让 Superb Warfare 飞机在方块坐标 `[x,y,z]` 上空盘旋。由驾驶员写入。

## `land/<uuid>`
<!-- guide:parts/land/<uuid> requires=superbwarfare -->

命令 Superb Warfare 飞机降落。由驾驶员写入文本：机场 id，或用 `home` 表示归属机场。固定翼飞机需要聚落跑道。

## `altitude/<uuid>`
<!-- guide:parts/altitude/<uuid> requires=superbwarfare -->

设置 Superb Warfare 飞机的飞行高度：0 贴地，1 巡航，2 高空。反馈读取当前档位。

## `sprint/<uuid>`
<!-- guide:parts/sprint/<uuid> requires=superbwarfare -->

开启或关闭 Superb Warfare 载具的加速。布尔值，带反馈；只有能加速的载具才有此部件。

## `decoy/<uuid>`
<!-- guide:parts/decoy/<uuid> requires=superbwarfare -->

释放 Superb Warfare 载具的诱饵弹。脉冲；只有携带诱饵弹的载具才有此部件。

## `target/<uuid>`
<!-- guide:parts/target/<uuid> requires=superbwarfare -->

让 Superb Warfare 固定炮位对准目标。
数据值为实体 UUID 文本，或方块坐标 `[x,y,z]`。角度按火炮弹道计算，打不到的目标会被拒绝。
需要精确的偏航和俯仰时使用 `aim/<uuid>`。开火前等待瞄准到位。
