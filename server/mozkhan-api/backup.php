<?php
// Command line / cron only.
//   php backup.php                     writes ~/mozkhan-backups/mozkhan-YYYY-MM-DD.jsonl.gz, keeps the newest 14
//   php backup.php restore <file.gz>   puts the rows of that file back (rows added later are kept)
declare(strict_types=1);

if (isset($_SERVER['REQUEST_METHOD'])) {
    http_response_code(404);
    exit;
}
define('MOZKHAN_LIBRARY', true);
require __DIR__ . '/api.php';
$config = require __DIR__ . '/config.php';
$db = connect($config);
install($db);
$args = $_SERVER['argv'] ?? [];

if (($args[1] ?? '') === 'restore') {
    $in = gzopen($args[2] ?? '', 'rb');
    if ($in === false) {
        exit("cannot open the file\n");
    }
    $batch = [];
    $n = 0;
    while (($line = gzgets($in)) !== false) {
        $batch[] = json_decode($line, true);
        $n++;
        if (count($batch) === 500) {
            push($db, $batch);
            $batch = [];
        }
    }
    push($db, $batch);
    gzclose($in);
    echo "restored $n rows\n";
    exit;
}

// outside public_html, so the file cannot be downloaded from the web
$dir = (string) ($config['backup_dir'] ?? ((getenv('HOME') ?: dirname(__DIR__, 2)) . '/mozkhan-backups'));
if (!is_dir($dir) && !mkdir($dir, 0700, true)) {
    exit("cannot create $dir\n");
}
$file = $dir . '/mozkhan-' . date('Y-m-d') . '.jsonl.gz';
$out = gzopen($file, 'wb');
$rows = $db->query('SELECT coll, id, data FROM mk_docs ORDER BY seq');
while ($row = $rows->fetch(PDO::FETCH_ASSOC)) {
    $doc = ['c' => $row['coll'], 'id' => $row['id'], 'd' => json_decode($row['data'], true)];
    gzwrite($out, json_encode($doc, JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION) . "\n");
}
gzclose($out);
$all = glob($dir . '/mozkhan-*.jsonl.gz') ?: [];
rsort($all);
foreach (array_slice($all, 14) as $old) {
    unlink($old);
}
echo "saved $file\n";
