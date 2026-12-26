# Spark108-Core

Библиотека для Minecraft 1.21.1 и NeoForge 21.1.248 управляет JSON-конфигурациями и выделением областей. Настройки меняются командой `/cmgr`. Клиент показывает границы области, выбранной на сервере.

## Установка и сборка

Для сборки нужен JDK 21. Запустите `./gradlew build` или `.\gradlew.bat build` в Windows. Установите `build/libs/Spark108-Core-neoforge-1.21.1-1.2.0.jar` на клиент и сервер. Для сборки без загрузки WorldEdit из Modrinth укажите путь к его JAR через `-PworldEditJar=/path/to/worldedit-mod-7.3.8.jar`.

## Регистрация конфигурации

В проекте мода подключите JAR как зависимость.

```groovy
dependencies {
    implementation files('libs/Spark108-Core-neoforge-1.21.1-1.2.0.jar')
}
```

В `META-INF/neoforge.mods.toml` укажите зависимость, чтобы ядро инициализировалось прежде мода-потребителя.

```toml
[[dependencies.welcome]]
modId="spark108core"
type="required"
versionRange="[1.2.0,)"
ordering="AFTER"
side="BOTH"
```

В конструкторе подпишитесь на изменения, зарегистрируйте секцию и примените начальные значения.

```java
package example.welcome;

import net.neoforged.fml.common.Mod;
import ru.spark108.core.ConfigManager;
import ru.spark108.core.ConfigurationSection;

@Mod(WelcomeMod.MOD_ID)
public final class WelcomeMod {
    public static final String MOD_ID = "welcome";

    private String greeting;
    private int limit;

    public WelcomeMod() {
        ConfigurationSection config = new ConfigurationSection(MOD_ID)
                .add("greeting", "Привет")
                .add("limit", 10);
        config.addChangeListener(this::applyConfig);
        ConfigManager.register(config);
        applyConfig(config);
    }

    private void applyConfig(ConfigurationSection config) {
        greeting = config.get("greeting", String.class);
        limit = config.get("limit", Integer.class);
    }
}
```

`new ConfigurationSection(modId, fileName, root)` задаёт путь `config/<root>/<mod_id>/<file>.json`. Если опустить `fileName` и `root`, используются `config` и `spark108` соответственно. У `ConfigManager.get` те же параметры и значения по умолчанию. Имена компонентов пути могут содержать латинские буквы, цифры, дефисы и подчёркивания. Ключи могут содержать точки, но должны быть без пробелов.

`add` принимает любой сериализуемый Gson объект. `section.get(key)` возвращает копию значения как `JsonElement`. Для чтения в Java-тип используйте `section.get(key, MyType.class)`, а для обобщённых типов передайте `Type`, полученный через Gson `TypeToken`.

При регистрации менеджер создаёт отсутствующий файл и загружает существующий. Если в существующем файле отсутствуют некоторые из объявленных ключей, менеджер подставит их значения по умолчанию. `ConfigManager.get` возвращает тот же объект секции, поэтому повторно запрашивать его после изменения не требуется.

Обработчики вызываются после каждого успешного `set`, подтверждённого `reset` и `reload` для своей секции. Обновлённые значения уже доступны через `get`. Первое чтение происходит в `register`, поэтому начальные значения можно применить сразу после регистрации, как в примере.

## Команда `/cmgr`

Для команды нужны права оператора уровня 2.

| Команда | Действие |
| --- | --- |
| `/cmgr get <root>.<mod_id>.<file>.<key>` | Показать текущее значение поля |
| `/cmgr set <root>.<mod_id>.<file>.<key> <value>` | Сохранить и сразу применить значение |
| `/cmgr reset <root>.<mod_id>.<file>.<key>` | Восстановить значение по умолчанию после повторного вызова команды |
| `/cmgr list [<root>[.<mod_id>[.<file>]]]` | Показать известные корни, моды, файлы или ключи |
| `/cmgr reload` | Перечитать файлы всех зарегистрированных секций |

Клавиша Tab подсказывает подкоманды и текущую часть адреса. После выбора корня, ID мода или файла введите точку и нажмите Tab для следующего уровня. `get`, `set` и `reset` подсказывают ключи, а `list` дополняет адрес до имени файла. После полного адреса в `set` введите пробел и нажмите Tab. Для `boolean` появятся `true` и `false`, для `enum` — его значения в JSON с учётом `@SerializedName`.

Первый вызов `reset` показывает значение по умолчанию. Для подтверждения повторите ту же команду от того же отправителя.

Строки можно вводить обычным текстом, в том числе с пробелами, или как JSON-строки в кавычках. Для остальных типов используется JSON.

```text
/cmgr set spark108.welcome.config.greeting &aДобро пожаловать
/cmgr get spark108.welcome.config.greeting
/cmgr reset spark108.welcome.config.greeting
/cmgr list spark108.welcome.config
```

В чате цветом выделяются адреса, заголовки и статусы. `list` показывает количество найденных записей и выводит каждую на своей строке. Значение `&aДобро пожаловать` сохраняется и выводится буквально. Если в значении есть символ `§`, команда показывает его как `\u00a7`, а файл и API сохраняют исходное значение.

Если при `reload` файл содержит ошибку или не читается, менеджер сообщает адрес секции и сохраняет её последние рабочие значения. Остальные секции продолжают загружаться.

## Выделение областей

`Spark108Core.getSelectionManager()` доступен после инициализации ядра. Параметр игрока имеет тип `ServerPlayer`, а координаты точки возвращаются как `BlockPos`. Вызывайте методы менеджера в серверном потоке.

- `setPosition(player, first, args...)` ставит точку под ногами игрока или передаёт команду WorldEdit. При делегировании метод возвращает `null`.
- `clearSelection(player)` снимает выделение игрока и возвращает `true`, если использовалось встроенное выделение.
- `getSelection(player)` возвращает полное выделение текущего мира или `null`. Координаты границ включительны, а `contains(x, y, z)` проверяет принадлежность блока фактической форме выделения. Методы `isCuboid()` и `isCylinder()` определяют прямоугольную и цилиндрическую области.

Поддерживаются мод WorldEdit 7.3 для NeoForge и плагин WorldEdit 7 на совместимом гибридном сервере с Bukkit API. При их отсутствии ядро хранит две точки игрока. Если у клиента нет WorldEdit CUI, ядро показывает форму области с чётким контуром и гранями с непрозрачностью 25%. Поддерживаются режимы `cuboid`, `extend`, `poly`, `ellipsoid`, `sphere`, `cyl` и `convex`. Блок первой точки имеет зелёный контур, а остальные точки отмечаются красным. У многоугольника WorldEdit хранит горизонтальные координаты вершин, поэтому они показаны на нижней границе. У сферы, эллипсоида и цилиндра отмечается центр, а радиусы видны по форме области.

Ядро передаёт выделение по собственному каналу `spark108core:selection_preview`. Для этого достаточно установить его с обеих сторон. Без клиента WorldEdit CUI не вызывайте `/we cui`, эта команда принудительно включает в WorldEdit отправку пакетов CUI.

Параметр `selectionPreviewEnabled` в `config/spark108/core/config.json` включён по умолчанию. На сервере он управляет отправкой рамки всем клиентам с ядром. Локальный параметр клиента управляет её отображением. Выделение и API продолжают работать при выключенной визуализации.

```text
/cmgr set spark108.core.config.selectionPreviewEnabled false
/cmgr set spark108.core.config.selectionPreviewEnabled true
```
