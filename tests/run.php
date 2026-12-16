<?php
declare(strict_types=1);

// The installed Composer graph is the PAM Native under test; a source
// checkout is only used when PAM_NATIVE_PHP_ROOT points at one.
$installed = dirname(__DIR__) . '/vendor/pushinbr/pam-native/packages/native/src';
$roots = [
    'Pam\\Native\\ShareExtension\\' => dirname(__DIR__) . '/src/',
    'Pam\\Native\\' => (getenv('PAM_NATIVE_PHP_ROOT') ?: (is_dir($installed) ? $installed : dirname(__DIR__, 2) . '/../pam-native/packages/native/src')) . '/',
];
spl_autoload_register(static function (string $class) use ($roots): void {
    foreach ($roots as $prefix => $root) {
        if (str_starts_with($class, $prefix)) {
            $file = $root . str_replace('\\', '/', substr($class, strlen($prefix))) . '.php';
            if (is_file($file)) {
                require $file;
            }
            return;
        }
    }
});

use Pam\Native\ShareExtension\SharedItemKind;

$package = dirname(__DIR__);
$tests = 0;
$failures = 0;
$check = static function (string $name, bool $passed) use (&$tests, &$failures): void {
    $tests++;
    if (!$passed) {
        $failures++;
    }
    echo ($passed ? 'PASS ' : 'FAIL ') . $name . "\n";
};
$json = static fn (string $path): array => json_decode(
    (string) file_get_contents($package . '/' . $path),
    true,
    flags: JSON_THROW_ON_ERROR,
);
$mime = '~^[a-z0-9!#$&^_.+*-]+/(?:[a-z0-9!#$&^_.+*-]+|\*)$~';
// Mirrors PAM Native's resolution of plugins.<configKey> (accept, multiple).
$validShareConfig = static function (array $config) use ($mime): bool {
    if (array_diff(array_keys($config), ['accept', 'multiple']) !== []) {
        return false;
    }
    $accept = $config['accept'] ?? ['*/*'];
    if (!is_array($accept) || !array_is_list($accept) || $accept === [] || count($accept) > 16
        || count(array_unique($accept)) !== count($accept)) {
        return false;
    }
    foreach ($accept as $type) {
        if (!is_string($type) || preg_match($mime, $type) !== 1) {
            return false;
        }
    }
    $multiple = $config['multiple'] ?? true;
    if (is_bool($multiple)) {
        return true;
    }

    return is_array($multiple) && array_is_list($multiple) && array_diff($multiple, $accept) === [];
};

$check(
    'shared item kinds are sequential',
    array_map(static fn (SharedItemKind $kind): int => $kind->value, SharedItemKind::cases()) === [1, 2, 3],
);

$plugin = $json('pam-native.plugin.json');
$check(
    'share types are declared for PAM Native to generate, defaulting to */*',
    ($plugin['share'] ?? null) === ['configKey' => 'shareExtension', 'accept' => ['*/*'], 'multiple' => true],
);
$check(
    'the plugin requires the PAM Native release that reads share and no capability its runtime lacks',
    version_compare($plugin['pamNative']['minimum'], '1.16.0', '>=')
        && !isset($plugin['capabilities']),
);
$check(
    'Android intent filters are not hardcoded in a manifest fragment',
    ($plugin['android']['manifest'] ?? null) === 'android/src/main/AndroidManifest.xml'
        && !str_contains((string) file_get_contents($package.'/android/src/main/AndroidManifest.xml'), '<intent-filter>')
        && str_contains((string) file_get_contents($package.'/android/src/main/AndroidManifest.xml'), 'PluginHostProvider'),
);
$infoPlist = (string) file_get_contents($package . '/ios/ShareExtension/Info.plist');
$check(
    'the iOS activation rule is generated, not hardcoded',
    !str_contains($infoPlist, 'NSExtensionActivationRule')
        && str_contains($infoPlist, 'com.apple.share-services'),
);
$check(
    'composer requires a PAM Native release with share configuration (1.46+) matching the manifest',
    (static function () use ($json): bool {
        $required = ltrim((string) $json('composer.json')['require']['pushinbr/pam-native'], '^');
        $required = preg_match('/^\d+\.\d+$/', $required) === 1 ? $required . '.0' : $required;
        $range = $json('pam-native.plugin.json')['pamNative'];
        return version_compare($required, '1.46.0', '>=')
            && version_compare($required, (string) $range['minimum'], '==')
            && $range['maximumExclusive'] === '2.0.0';
    })(),
);

$example = $json('example/pam-native.json');
$check(
    'the example narrows the share sheet to text, images and videos',
    ($example['plugins']['shareExtension'] ?? null) === [
        'accept' => ['text/plain', 'image/*', 'video/*'],
        'multiple' => ['image/*', 'video/*'],
    ] && $validShareConfig($example['plugins']['shareExtension']),
);
$check(
    'share configuration validation mirrors PAM Native',
    $validShareConfig([])
        && $validShareConfig(['accept' => ['application/pdf'], 'multiple' => false])
        && !$validShareConfig(['accept' => []])
        && !$validShareConfig(['accept' => ['Image/*']])
        && !$validShareConfig(['accept' => ['image/*'], 'multiple' => ['video/*']])
        && !$validShareConfig(['accept' => ['image/*'], 'types' => []]),
);

$limits = new \Pam\Native\ShareExtension\IncomingShareLimits();
$check('defaults match media upload and post/reel item budgets', $limits->toPayload() === [
    'maximumBytes' => 314_572_800, 'maximumItems' => 20, 'maximumVideoItems' => 1, 'retentionHours' => 24,
]);
$custom = new \Pam\Native\ShareExtension\IncomingShareLimits(1024, 5, 2);
$check('limits configurable by app', $custom->toPayload()['maximumItems'] === 5);
$check('retention configurable by app', (new \Pam\Native\ShareExtension\IncomingShareLimits(retentionHours: 6))->toPayload()['retentionHours'] === 6);
foreach ([[0, 20, 1], [1, 0, 1], [1, 33, 1], [1, 2, 3], [1, 2, 1, 0], [1, 2, 1, 721]] as $invalid) {
    try {
        new \Pam\Native\ShareExtension\IncomingShareLimits(...$invalid);
        $check('invalid limits rejected', false);
    } catch (InvalidArgumentException) {
        $check('invalid limits rejected', true);
    }
}
$check('error codes are sequential', array_column(\Pam\Native\ShareExtension\IncomingShareError::cases(), 'value') === [1, 2, 3]);
$share = new \Pam\Native\ShareExtension\IncomingShare('', '', '', [], 'event-1');
$check('event identifier exposed without breaking old constructors', $share->eventId === 'event-1'
    && (new \Pam\Native\ShareExtension\IncomingShare('', '', '', []))->eventId === '');
$decode = new ReflectionMethod(\Pam\Native\ShareExtension\IncomingShares::class, 'decode');
$payload = \Pam\Native\Internal\Wire::map([
    'available' => true, 'eventId' => 'stable-event', 'files' => '[]', 'text' => 'hello',
]);
$check('wire decoding preserves event identity', $decode->invoke(null, $payload)->eventId === 'stable-event');
foreach (\Pam\Native\ShareExtension\IncomingShareError::cases() as $reason) {
    try {
        $decode->invoke(null, \Pam\Native\Internal\Wire::map([
            'available' => false, 'eventId' => 'failed-event', 'errorCode' => $reason->value,
        ]));
        $check('typed native error', false);
    } catch (\Pam\Native\ShareExtension\IncomingShareException $error) {
        $check('typed native error', $error->reason === $reason && $error->eventId === 'failed-event');
    }
}

$transport = new class implements \Pam\Native\Modules\NativeModuleTransport {
    public int $calls = 0;
    public int $lastId = 0;
    public function invoke(int $requestId, string $module, string $method, string $payload, Closure $complete): void
    {
        $this->calls++;
        $this->lastId = $requestId;
    }
};
\Pam\Native\Modules\NativeModules::useTransport($transport);
$received = 0;
$subscription = \Pam\Native\ShareExtension\IncomingShares::listen(static function () use (&$received): void { $received++; });
$callbacks = new ReflectionProperty(\Pam\Native\Internal\Runtime::class, 'moduleCallbacks');
$pending = $callbacks->getValue()[$transport->lastId];
try {
    $pending(\Pam\Native\ModuleResultStatus::Success, \Pam\Native\Internal\Wire::map([
        'available' => false, 'eventId' => 'too-large', 'errorCode' => 1,
    ]));
} catch (\Pam\Native\ShareExtension\IncomingShareException) {
    $check('listener rearms after a typed intake error', $transport->calls === 2);
}
$pending = $callbacks->getValue()[$transport->lastId];
$pending(\Pam\Native\ModuleResultStatus::Success, $payload);
$check('a successful share still arrives after an error', $received === 1 && $transport->calls === 3);
// iOS ends a stale wait with this result when a newer one replaces it.
$pending = $callbacks->getValue()[$transport->lastId];
$supersededError = null;
try {
    $pending(\Pam\Native\ModuleResultStatus::Failure, 'superseded');
} catch (RuntimeException $error) {
    $supersededError = $error;
}
$pending(\Pam\Native\ModuleResultStatus::Success, $payload);
$check('a superseded wait is ignored and keeps the listener', $supersededError === null && $received === 2);
\Pam\Native\ShareExtension\IncomingShares::unsubscribe($subscription);

$sent = [];
$releaseTransport = new class($sent) implements \Pam\Native\Modules\NativeModuleTransport {
    public function __construct(private array &$sent) {}
    public function invoke(int $requestId, string $module, string $method, string $payload, Closure $complete): void
    {
        $this->sent[] = [$module, $method, \Pam\Native\Internal\Wire::decodeMap($payload), $requestId];
    }
};
\Pam\Native\Modules\NativeModules::useTransport($releaseTransport);
$released = null;
\Pam\Native\ShareExtension\IncomingShares::release($share, static function (bool $done) use (&$released): void { $released = $done; });
$callbacks->getValue()[$sent[0][3]](\Pam\Native\ModuleResultStatus::Success, \Pam\Native\Internal\Wire::map(['released' => true]));
$check('release sends the event id and reports the deletion', $sent[0][0] === 'incoming-share' && $sent[0][1] === 'release'
    && $sent[0][2] === ['eventId' => 'event-1'] && $released === true);
$legacy = null;
$check('a share without event id is never sent', \Pam\Native\ShareExtension\IncomingShares::release(
    new \Pam\Native\ShareExtension\IncomingShare('', '', '', []),
    static function (bool $done) use (&$legacy): void { $legacy = $done; },
) === null && $legacy === false && count($sent) === 1);
\Pam\Native\Modules\NativeModules::useTransport(null);
\Pam\Native\ShareExtension\IncomingShares::resetRuntime();

echo "{$tests} tests, {$failures} failures\n";
$failures += require __DIR__.'/privacy-manifests.php';
exit($failures === 0 ? 0 : 1);
