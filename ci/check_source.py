from pathlib import Path
import re
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
network=(root/'TMessagesProj/jni/tgnet/ConnectionsManager.cpp').read_text()
assert 'YOUR_SERVER_IP' not in network and '"2.27.202.74"' in network
key=(root/'TMessagesProj/jni/tgnet/Handshake.cpp').read_text()
assert '0x6bb4ef2562bfd423' in key
assert 'max-page-size=16384' in (root/'TMessagesProj/jni/CMakeLists.txt').read_text()
for path in (root/'TMessagesProj/src/main/res').glob('values*/strings.xml'):
    tree=ET.parse(path)
    names=[node.attrib.get('name') for node in tree.getroot()]
    assert len(names)==len(set(names)), f'Duplicate resource names: {path}'
    # Renaming visible text must never rename resource identifiers referenced by Java.
    for identifier in ('TelegramVersion','TelegramPremium','UseProxyTelegramInfo2'):
        if path.parent.name=='values': assert identifier in names, identifier
    assert all('Testgram' not in ''.join(node.itertext()) for node in tree.getroot()), str(path)
    if path.parent.name in ('values','values-ru'):
        assert 'AstraNews' in names and 'AstraNewsForYou' in names
assert '"Russian"' in (root/'TMessagesProj/src/main/java/org/telegram/messenger/LocaleController.java').read_text()
assert 'class NewsActivity extends AstraNewsFragment' in (root/'TMessagesProj/src/main/java/org/telegram/ui/NewsActivity.java').read_text()
print('Server IP, RSA key, News, Russian resources and native page-size configuration verified')

ru=ET.parse(root/'TMessagesProj/src/main/res/values-ru/strings.xml').getroot()
ru_names={node.attrib.get('name') for node in ru}
assert len(ru_names)>10000, 'Russian must be bundled, not depend on a cloud download'
for family in ('Subscribers','CommentsNoNumber','Option'):
    for suffix in ('zero','one','two','few','many','other'):
        assert family+'_'+suffix in ru_names, (family,suffix)
image=(root/'TMessagesProj/jni/image.cpp').read_text()
assert not re.search(r'"AndroidBitmap_[^"]*"\s*\+\s*reason',image), 'JNI error message uses pointer arithmetic'
print('Russian plural forms and bitmap failure paths verified')

import json
properties = (root / 'gradle.properties').read_text()
package = re.search(r'^APP_PACKAGE=(.+)$', properties, re.M).group(1).strip()
for module in ('TMessagesProj_App', 'TMessagesProj_AppStandalone'):
    firebase = json.loads((root / module / 'google-services.json').read_text())
    info = firebase['project_info']
    assert info['project_id'] == 'astragram-113b8', 'Use the AstraGram Firebase project'
    app = next(client for client in firebase['client'] if client['client_info']['android_client_info']['package_name'] == package)
    assert app['client_info']['mobilesdk_app_id'].startswith('1:' + info['project_number'] + ':android:')
    assert len(app['api_key'][0]['current_key']) > 20
print('AstraGram Firebase project, sender ID and Android application ID verified')

main_tabs = (root/'TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java').read_text()
assert 'return new NewsActivity();' in main_tabs
assert 'private static final int POSITION_NEWS = 0;' in main_tabs
assert 'private static final int POSITION_CHATS = 1;' in main_tabs
assert 'GlassTabView.TabAnimation.NEWS' in main_tabs
feed = (root/'TMessagesProj/src/main/java/org/telegram/tgnet/tl/TL_feed.java').read_text()
for constructor in ('0x7e76d7d3', '0x33b8e5eb', '0xba7a1dba', '0x9f2958dc', '0xb436c1ff'):
    assert constructor in feed, constructor
connections = (root/'TMessagesProj/src/main/java/org/telegram/tgnet/ConnectionsManager.java').read_text()
assert 'org.telegram.tgnet.tl.AstraNewsApi.transport(originalObject)' in connections
for locale in ('values', 'values-ru'):
    names = {node.attrib.get('name') for node in ET.parse(root/'TMessagesProj/src/main/res'/locale/'strings.xml').getroot()}
    for key in ('MainTabsNews', 'NewsForYou', 'NewsCompact', 'NewsExpanded', 'NewsInterests', 'NewsSaveInterests', 'NewsNewPosts'):
        assert key in names, (locale, key)
print('Original News bottom tab, private-server feed RPCs and English/Russian resources verified')

internal = connections[connections.index('private void sendRequestInternal('):]
assert 'org.telegram.tgnet.tl.AstraNewsApi.transport(originalObject)' in internal
print('Synchronous News telemetry uses the server extension too')
