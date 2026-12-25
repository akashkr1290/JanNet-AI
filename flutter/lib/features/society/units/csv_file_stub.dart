/// CSV files are chosen on the website only; in the Android app the list is pasted.
const bool available = false;

/// Lets the person choose a file and returns its text, or null.
Future<String?> pick() async => null;

/// Calls [onText] for a file dropped anywhere on the page, until the returned
/// function is called.
void Function() listenForDrop(void Function(String text) onText) => () {};

/// Saves [text] as a file.
void download(String name, String text) {}
