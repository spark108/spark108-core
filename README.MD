# Spark108-Core

Библиотека JSON-конфигураций и выделения областей для модов Minecraft Forge 1.7.10. Для сборки нужен JDK 8. Запустите `./gradlew build` или `.\gradlew.bat build` в Windows. В `build/libs` появятся два файла.

- `Spark108-Core-1.2.jar` положите в папку `mods` клиента или сервера Forge.
- `Spark108-Core-1.2-dev.jar` подключите как зависимость в среде разработки ForgeGradle с MCP-именами.

## Регистрация конфигурации

Положите `Spark108-Core-1.2-dev.jar` в папку `libs` своего проекта и добавьте зависимость в его `build.gradle`.

```groovy
dependencies {
    implementation files('libs/Spark108-Core-1.2-dev.jar')
}
```

Для старого шаблона ForgeGradle с Gradle 2.x используйте `compile files('libs/Spark108-Core-1.2-dev.jar')`. При установке готового мода положите обычный `Spark108-Core-1.2.jar` рядом с ним в папку `mods`.

Зависимость в `@Mod` задаёт порядок загрузки. В `preInit` сначала зарегистрируйте обработчик, затем секцию и примените загруженные значения.

```java
package example.welcome;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import ru.spark108.core.ConfigManager;
import ru.spark108.core.ConfigurationSection;

@Mod(modid = WelcomeMod.MOD_ID, name = "Welcome Mod", version = "1.0",
        dependencies = "required-after:spark108core")
public final class WelcomeMod {
    public static final String MOD_ID = "welcome";

    private String greeting;
    private int limit;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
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

`Spark108Core.getSelectionManager()` доступен после `preInit` ядра. Мод-потребитель может добавить в `@Mod` зависимость `required-after:spark108core@[1.2,)`. Вызывайте методы менеджера в серверном потоке.

- `setPosition(player, first, args...)` ставит точку под ногами игрока или передаёт команду WorldEdit. При делегировании метод возвращает `null`.
- `clearSelection(player)` снимает выделение игрока и возвращает `true`, если использовалось встроенное выделение.
- `getSelection(player)` возвращает полное выделение текущего мира или `null`. Координаты границ включительны, а `contains(x, y, z)` проверяет принадлежность блока фактической форме выделения. Методы `isCuboid()` и `isCylinder()` определяют прямоугольную и цилиндрическую области.

Поддерживаются мод WorldEdit для Forge и плагин WorldEdit на Bukkit-совместимом Forge-сервере. При их отсутствии ядро хранит две точки игрока. Если у клиента нет WorldEdit CUI, ядро показывает форму области с чётким контуром и гранями с непрозрачностью 25%. Поддерживаются режимы `cuboid`, `extend`, `poly`, `ellipsoid`, `sphere`, `cyl` и `convex`. Блок первой точки имеет зелёный контур, а остальные точки отмечаются красным. У многоугольника WorldEdit хранит горизонтальные координаты вершин, поэтому они показаны на нижней границе. У сферы, эллипсоида и цилиндра отмечается центр, а радиусы видны по форме области.

Параметр `selectionPreviewEnabled` в `config/spark108/core/config.json` включён по умолчанию. На сервере он управляет отправкой рамки всем клиентам с ядром. Локальный параметр клиента управляет её отображением. Выделение и API продолжают работать при выключенной визуализации.

```text
/cmgr set spark108.core.config.selectionPreviewEnabled false
/cmgr set spark108.core.config.selectionPreviewEnabled true
```
