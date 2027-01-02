<?php
// MozKhan sync server: one shop, PHP 7.4+ (64-bit) and MySQL 5.7+ / MariaDB 10.3+.
// Every request is a POST with a JSON body {"a": "ping|push|pull", "schema": N, ...} and the header X-Mozkhan-Key.
declare(strict_types=1);

const COLLECTIONS = ['products', 'moves', 'docs', 'sales', 'items', 'expenses', 'customers', 'payments', 'recipes', 'cheques', 'closes', 'records'];
const IMMUTABLE = ['moves', 'items'];        // written once, never changed
const VOIDABLE = ['docs', 'sales'];          // their sticky flag is "voided", everywhere else "deleted"
const PAGE_ROWS = 500;
const PAGE_BYTES = 1000000;

function reply(int $status, array $body): void
{
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    echo json_encode($body, JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION);
    exit;
}

function connect(array $config): PDO
{
    return new PDO(
        "mysql:host={$config['db_host']};dbname={$config['db_name']};charset=utf8mb4",
        $config['db_user'],
        $config['db_pass'],
        [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION, PDO::ATTR_EMULATE_PREPARES => false]
    );
}

function install(PDO $db): void
{
    $db->exec('CREATE TABLE IF NOT EXISTS mk_docs (
        coll VARCHAR(16) NOT NULL,
        id VARCHAR(190) NOT NULL,
        data MEDIUMTEXT NOT NULL,
        seq BIGINT NOT NULL,
        PRIMARY KEY (coll, id),
        UNIQUE KEY mk_docs_seq (seq)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin');
    $db->exec('CREATE TABLE IF NOT EXISTS mk_meta (k VARCHAR(16) NOT NULL PRIMARY KEY, v BIGINT NOT NULL) ENGINE=InnoDB');
    $db->exec("INSERT IGNORE INTO mk_meta (k, v) VALUES ('seq', 0), ('schema', 0)");
}

function meta(PDO $db, string $k, bool $lock = false): int
{
    $q = $db->prepare('SELECT v FROM mk_meta WHERE k = ?' . ($lock ? ' FOR UPDATE' : ''));
    $q->execute([$k]);
    return (int) $q->fetchColumn();
}

function canonical(array $doc): string
{
    ksort($doc);
    return (string) json_encode($doc, JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION);
}

/** Newest updatedAt wins, but voided / deleted can only go from false to true (same rules as the app). */
function merge(string $coll, array $old, array $new): array
{
    $flag = in_array($coll, VOIDABLE, true) ? 'voided' : 'deleted';
    $oldTs = (int) ($old['updatedAt'] ?? 0);
    $newTs = (int) ($new['updatedAt'] ?? 0);
    $out = $newTs >= $oldTs ? array_merge($old, $new) : array_merge($new, $old);
    $out[$flag] = !empty($old[$flag]) || !empty($new[$flag]);
    $out['updatedAt'] = max($oldTs, $newTs);
    return $out;
}

function push(PDO $db, array $docs): array
{
    $db->beginTransaction();
    // The counter row stays locked until commit: pushes run one after another, so a reader can never
    // see seq N+1 before seq N is visible (which would make it skip a change for ever).
    $seq = meta($db, 'seq', true);
    $find = $db->prepare('SELECT data FROM mk_docs WHERE coll = ? AND id = ?');
    $save = $db->prepare('INSERT INTO mk_docs (coll, id, data, seq) VALUES (?, ?, ?, ?)
        ON DUPLICATE KEY UPDATE data = VALUES(data), seq = VALUES(seq)');
    foreach ($docs as $doc) {
        $coll = $doc['c'] ?? null;
        $id = $doc['id'] ?? null;
        $data = $doc['d'] ?? null;
        if (!in_array($coll, COLLECTIONS, true) || !is_string($id) || $id === '' || strlen($id) > 190 || !is_array($data)) {
            $db->rollBack();
            reply(400, ['error' => 'bad document']);
        }
        $find->execute([$coll, $id]);
        $stored = $find->fetchColumn();
        $find->closeCursor();
        if ($stored === false) {
            $out = $data;
        } elseif (in_array($coll, IMMUTABLE, true)) {
            continue;
        } else {
            $old = json_decode($stored, true);
            $out = merge($coll, $old, $data);
            // A repeated upload changes nothing. A stale one gets a new seq too, so that phone receives the truth.
            if (canonical($out) === canonical($old) && canonical($data) === canonical($old)) {
                continue;
            }
        }
        $save->execute([$coll, $id, canonical($out), ++$seq]);
    }
    $db->prepare("UPDATE mk_meta SET v = ? WHERE k = 'seq'")->execute([$seq]);
    $db->commit();
    return ['ok' => true];
}

function pull(PDO $db, int $since): array
{
    // the server was reinstalled or restored: the phone has to start again from zero
    if ($since > meta($db, 'seq')) {
        return ['ok' => true, 'reset' => true, 'docs' => [], 'next' => 0, 'more' => true];
    }
    $q = $db->prepare('SELECT coll, id, data, seq FROM mk_docs WHERE seq > ? ORDER BY seq LIMIT ' . (PAGE_ROWS + 1));
    $q->execute([$since]);
    $docs = [];
    $bytes = 0;
    $next = $since;
    $more = false;
    while ($row = $q->fetch(PDO::FETCH_ASSOC)) {
        if (count($docs) >= PAGE_ROWS || $bytes >= PAGE_BYTES) {
            $more = true;
            break;
        }
        $docs[] = ['c' => $row['coll'], 'id' => $row['id'], 'd' => json_decode($row['data'], true)];
        $bytes += strlen($row['data']);
        $next = (int) $row['seq'];
    }
    return ['ok' => true, 'docs' => $docs, 'next' => $next, 'more' => $more];
}

function ping(PDO $db): array
{
    install($db);
    $counts = [];
    foreach ($db->query('SELECT coll, COUNT(*) FROM mk_docs GROUP BY coll')->fetchAll(PDO::FETCH_NUM) as $row) {
        $counts[$row[0]] = (int) $row[1];
    }
    return ['ok' => true, 'counts' => (object) $counts];
}

function handle(): void
{
    if (PHP_INT_SIZE < 8) {
        reply(500, ['error' => '64-bit PHP is required']);
    }
    $configFile = __DIR__ . '/config.php';
    if (!is_file($configFile)) {
        reply(500, ['error' => 'config.php is missing']);
    }
    $config = require $configFile;
    $key = (string) ($config['key'] ?? '');
    if (strlen($key) < 24) {
        reply(500, ['error' => 'set a key of at least 24 characters in config.php']);
    }
    if (!hash_equals($key, (string) ($_SERVER['HTTP_X_MOZKHAN_KEY'] ?? ''))) {
        reply(401, ['error' => 'wrong key']);
    }
    $in = json_decode((string) file_get_contents('php://input'), true);
    if (!is_array($in)) {
        reply(400, ['error' => 'bad request']);
    }
    $action = $in['a'] ?? '';
    $db = connect($config);
    if ($action === 'ping') {
        install($db);
    }
    // an older app must never write into data that a newer app already upgraded
    $schema = (int) ($in['schema'] ?? 0);
    $current = meta($db, 'schema');
    if ($schema < $current) {
        reply(426, ['error' => 'update the app']);
    }
    if ($schema > $current) {
        $db->prepare("UPDATE mk_meta SET v = GREATEST(v, ?) WHERE k = 'schema'")->execute([$schema]);
    }
    if ($action === 'ping') {
        reply(200, ping($db));
    }
    if ($action === 'push') {
        reply(200, push($db, is_array($in['docs'] ?? null) ? $in['docs'] : []));
    }
    if ($action === 'pull') {
        reply(200, pull($db, (int) ($in['since'] ?? 0)));
    }
    reply(400, ['error' => 'unknown action']);
}

// backup.php includes this file only for its helpers
if (!defined('MOZKHAN_LIBRARY')) {
    ob_start('ob_gzhandler');
    try {
        handle();
    } catch (PDOException $e) {
        error_log('mozkhan: ' . $e->getMessage());
        // 42S02 = table not found: "ping" (connection test in the app) creates the tables
        reply(500, ['error' => $e->getCode() === '42S02' ? 'run the connection test first' : 'database error, see the PHP error log']);
    }
}
