# 连杀放宽 + 动作栏提示不再被血量蓝量盖住（2026-12-24）

- SG-PvE 1.2.6：连杀间隔默认 60 秒（线上 config.yml 的 streak.timeout-seconds 要从 8 改成 60，重启生效），悬赏板写规则，最后 10 秒倒数，/sgpve reload 前先存盘。
- PacketEvents 2.15.1（spigot 版）放 plugins\：AuraSkills 2.4.0 自带对接（hooks.packetevents），看到别的插件发动作栏就让开 2.5 秒。
  https://cdn.modrinth.com/data/HYKaKraK/versions/qayhOCO2/packetevents-spigot-2.15.1.jar
  SHA256 7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53
- 装了 AuraSkills 的区都适用（生存一区、空岛一区、酸岛一区）。
