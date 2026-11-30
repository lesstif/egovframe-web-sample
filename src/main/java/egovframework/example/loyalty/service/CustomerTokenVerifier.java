/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package egovframework.example.loyalty.service;

import java.util.Optional;

/**
 * Returns a trusted token subject, or empty if verification failed.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
@FunctionalInterface
public interface CustomerTokenVerifier {

	Optional<String> verify(String bearerToken);
}
