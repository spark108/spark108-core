# Spark108-Core

Библиотека JSON-конфигураций для модов Minecraft Forge 1.7.10. Для сборки нужен JDK 8. Запустите `./gradlew build` или `.\gradlew.bat build` в Windows. В `build/libs` появятся два файла.

- `Spark108-Core-1.0.jar` положите в папку `mods` клиента или сервера Forge.
- `Spark108-Core-1.0-dev.jar` подключите как зависимость в среде разработки ForgeGradle с MCP-именами.

## Регистрация конфигурации

Добавьте Spark108-Core в зависимости своего мода и укажите `dependencies = "required-after:spark108core"` в его аннотации `@Mod`. Регистрировать секции можно в `preInit` и на последующих этапах загрузки.

```java
import ru.spark108.core.ConfigManager;
import ru.spark108.core.ConfigurationSection;

// В обработчике preInit вашего мода
ConfigurationSection section = new ConfigurationSection("my_mod")
        .add("greeting", "Привет")
        .add("limit", 10)
        .add("allowedIds", new int[] {1, 2, 3});

section.addChangeListener(updated -> applyConfig(updated));
ConfigManager.register(section);
applyConfig(section); // Применяем значения после первого чтения с диска.

int limit = ConfigManager.get("my_mod").get("limit", Integer.class);
```

`new ConfigurationSection(modId, fileName, root)` задаёт путь `config/<root>/<mod_id>/<file>.json`. Если опустить `fileName` и `root`, используются `config` и `spark108` соответственно. У `ConfigManager.get` те же параметры и значения по умолчанию. Имена компонентов пути могут содержать латинские буквы, цифры, дефисы и подчёркивания. Ключи могут содержать точки, но должны быть без пробелов.

`add` принимает любой сериализуемый Gson объект. `section.get(key)` возвращает копию значения как `JsonElement`. Для чтения в Java-тип используйте `section.get(key, MyType.class)`, а для обобщённых типов передайте `Type`, полученный через Gson `TypeToken`.

При регистрации менеджер создаёт отсутствующий файл и загружает существующий. Если в существующем файле отсутствуют некоторые из объявленных ключей, менеджер подставит их значения по умолчанию. `ConfigManager.get` возвращает тот же объект секции, поэтому повторно запрашивать его после изменения не требуется.

Обработчики вызываются после каждого успешного `set` и `reload` для своей секции. Обновлённые значения уже доступны через `get`. Первое чтение происходит в `register`, поэтому начальные значения можно применить сразу после регистрации, как в примере.

## Команда `/cmgr`

Для команды нужны права оператора уровня 2.

| Команда | Действие |
| --- | --- |
| `/cmgr get <root>.<mod_id>.<file>.<key>` | Показать текущее значение поля |
| `/cmgr set <root>.<mod_id>.<file>.<key> <value>` | Сохранить и сразу применить значение |
| `/cmgr list [<root>[.<mod_id>[.<file>]]]` | Показать известные корни, моды, файлы или ключи |
| `/cmgr reload` | Перечитать файлы всех зарегистрированных секций |

Строки можно вводить обычным текстом, в том числе с пробелами, или как JSON-строки в кавычках. Для остальных типов используется JSON.

```text
/cmgr set spark108.my_mod.config.greeting Добро пожаловать
/cmgr set spark108.my_mod.config.allowedIds [1, 3, 5]
/cmgr get spark108.my_mod.config.limit
/cmgr list spark108.my_mod
```

Если при `reload` файл содержит ошибку или не читается, менеджер сообщает адрес секции и сохраняет её последние рабочие значения. Остальные секции продолжают загружаться.
