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
assert 'class AstraNewsActivity' in (root/'TMessagesProj/src/main/java/org/telegram/ui/AstraNewsActivity.java').read_text()
print('Server IP, RSA key, News, Russian resources and native page-size configuration verified')
