"""Check Portal's localized Android strings without building an APK."""

from pathlib import Path
import re
import xml.etree.ElementTree as ET


RES = Path(__file__).resolve().parents[1] / 'app/src/main/res'
FORMAT = re.compile(r'%(?:\d+\$)?[-+0 ,(]*\d*(?:\.\d+)?[dsfx%]')
UI = RES.parent / 'java/com/system/location/service/ui'
CJK_LITERAL = re.compile(r'"(?:[^"\\\n]|\\.)*[\u3040-\u30ff\u3400-\u9fff](?:[^"\\\n]|\\.)*"')
# Language names stay in their own languages. These three legacy serialization errors
# are also used outside the UI, during migration of previously stored route data.
NON_UI_LITERALS = {
    'settings/AppearanceScreen.kt': {'"简体中文"', '"繁體中文"', '"日本語"'},
    'mock/HistoricalRoute.kt': {'"名称不能为空"'},
    'mock/RouteJson.kt': {'"路线经纬度至少需要两个点"', '"路线经纬度格式错误"'},
}


def check_ui_literals():
    errors = []
    for file in sorted(UI.rglob('*.kt')):
        relative = file.relative_to(UI).as_posix()
        allowed = NON_UI_LITERALS.get(relative, set())
        for number, line in enumerate(file.read_text(encoding='utf-8').splitlines(), 1):
            if line.lstrip().startswith(('//', '/*', '*')):
                continue
            for literal in CJK_LITERAL.findall(line):
                if literal not in allowed:
                    errors.append(f'{relative}:{number}: check hardcoded UI text: {literal}')
    return errors


def read_resources(directory):
    resources = {}
    for file in sorted((RES / directory).glob('*.xml')):
        for node in ET.parse(file).getroot():
            if node.tag not in ('string', 'string-array', 'plurals'):
                continue
            if node.get('translatable') == 'false':
                continue
            key = (node.tag, node.attrib['name'])
            if key in resources:
                raise ValueError(f'{file}: duplicate {key}')
            items = [node] if node.tag == 'string' else list(node)
            signatures = []
            for item in items:
                text = ''.join(item.itertext())
                if not text.strip():
                    raise ValueError(f'{file}: empty {key}')
                if directory == 'values' and re.search(r'[\u3040-\u30ff\u3400-\u9fff]', text):
                    raise ValueError(f'{file}: check English fallback for {key}')
                signatures.append((item.get('quantity'), sorted(FORMAT.findall(text))))
            resources[key] = signatures
    if not resources:
        raise ValueError(f'{directory}: no strings found')
    return resources


def main():
    default = read_resources('values')
    errors = check_ui_literals()
    for directory in ('values-ja', 'values-b+zh+Hans', 'values-b+zh+Hant'):
        translated = read_resources(directory)
        for key in sorted(default.keys() | translated.keys()):
            if default.get(key) != translated.get(key):
                errors.append(f'{directory} {key}: expected {default.get(key)}, got {translated.get(key)}')
    if errors:
        raise SystemExit('\n'.join(errors))
    print(f'{len(default)} resources across 4 locales: keys, array lengths and formats match')


if __name__ == '__main__':
    main()
