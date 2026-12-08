// port-lint: source util.rs
package io.github.kotlinmania.walkdir.util

import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.path.Path

public fun deviceNum(arg0: Path): Result<ULong, Error> = Result.Err<ULong, Error>(Error.new(ErrorKind.Other, "walkdir: same_file_system option not supported on this platform"))
